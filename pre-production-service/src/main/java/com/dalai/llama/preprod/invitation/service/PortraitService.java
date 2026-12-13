package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import com.dalai.llama.preprod.invitation.domain.JobStatus;
import com.dalai.llama.preprod.invitation.domain.MediaKind;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteMedia;
import com.dalai.llama.preprod.invitation.domain.entity.InviteTemplate;
import com.dalai.llama.preprod.invitation.domain.entity.PortraitJob;
import com.dalai.llama.preprod.invitation.domain.entity.WalletEntry;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.PortraitJobView;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.PortraitRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.PortraitJobRepository;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayChatRequest;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayChatRequest.LlmGatewayMessage;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayChatResponse;
import com.dalai.llama.preprod.service.llmgateway.LlmGatewayClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;

/**
 * AI couple portraits in a chosen style, keeping the couple's own faces: their photo goes to the
 * image model as an identity reference (same llm-gateway path the cast face generator uses).
 * Paid up front from the couple's wallet; a failed job is refunded automatically. Runs on the
 * studio's own small thread pool and is polled by the client.
 */
@Slf4j
@Service
public class PortraitService {

    private static final EnumSet<MediaKind> SOURCES = EnumSet.of(MediaKind.COUPLE, MediaKind.MEMORY);
    private static final String[] FRAMINGS = {
            "full-length shot, both facing the camera",
            "close portrait, heads together, warm smiles",
            "candid moment, laughing, looking at each other",
            "wide scenic shot, the couple small in a grand setting"};

    private final PortraitJobRepository jobs;
    private final InvitationService invitations;
    private final TemplateService templates;
    private final MediaService media;
    private final WalletService wallet;
    private final LlmGatewayClient llmGateway;
    private final InvitationProperties properties;
    private final ExecutorService executor;
    private final Clock clock;

    public PortraitService(PortraitJobRepository jobs, InvitationService invitations, TemplateService templates,
                           MediaService media, WalletService wallet, LlmGatewayClient llmGateway,
                           InvitationProperties properties,
                           @Qualifier("invitationJobExecutor") ExecutorService executor,
                           @Qualifier("invitationClock") Clock clock) {
        this.jobs = jobs;
        this.invitations = invitations;
        this.templates = templates;
        this.media = media;
        this.wallet = wallet;
        this.llmGateway = llmGateway;
        this.properties = properties;
        this.executor = executor;
        this.clock = clock;
    }

    @Transactional
    public PortraitJobView start(UUID accountId, UUID invitationId, PortraitRequest r) {
        Invitation inv = invitations.requireEditable(accountId, invitationId);
        InviteTemplate style = templates.requireLive(r.styleCode(), TemplateKind.PORTRAIT);
        List<InviteMedia> sources = r.mediaIds().stream().map(id -> media.require(inv.getId(), id)).toList();
        if (sources.stream().anyMatch(m -> !SOURCES.contains(m.getKind()))) {
            throw InvitationException.badRequest("BAD_SOURCE", "Use your own uploaded photos for portraits");
        }
        requirePaid(inv);
        sources.forEach(media::recordConsent); // r.consent is enforced true by validation

        boolean included = jobs.countByInvitationIdAndStatusNot(inv.getId(), JobStatus.FAILED) < properties.getPortraitPacksIncluded();
        long price = (included ? 0 : properties.priceOf(ChargeAction.PORTRAIT_PACK)) + style.getPricePaise();
        WalletEntry charge = wallet.charge(accountId, ChargeAction.PORTRAIT_PACK, price, inv.getId(),
                "portrait:" + r.idempotencyKey(), style.getName() + " portraits").orElse(null);

        PortraitJob job = new PortraitJob();
        job.setInvitationId(inv.getId());
        job.setStyleCode(style.getCode());
        job.setStatus(JobStatus.QUEUED);
        job.setSourceMediaIds(String.join(",", r.mediaIds().stream().map(UUID::toString).toList()));
        job.setCostPaise(price);
        job.setChargeEntryId(charge == null ? null : charge.getId());
        job.setCreatedAt(OffsetDateTime.now(clock));
        PortraitJob saved = jobs.save(job);

        String prompt = TemplateService.parse(style.getSpec()).path("prompt").asText(style.getName());
        runAfterCommit(() -> run(saved.getId(), prompt));
        return view(saved);
    }

    /** AI costs us money per call: only invitations that have been paid for (published) may order. */
    static void requirePaid(Invitation inv) {
        if (!inv.isPaid()) {
            throw InvitationException.paymentRequired("AI portraits and videos unlock once you publish. Publishing includes them.");
        }
    }

    @Transactional(readOnly = true)
    public List<PortraitJobView> list(UUID accountId, UUID invitationId) {
        Invitation inv = invitations.requireOwned(accountId, invitationId);
        return jobs.findByInvitationIdOrderByCreatedAtDesc(inv.getId()).stream().map(this::view).toList();
    }

    /** Runs on the studio pool. Each output is saved as soon as it exists, so a late failure keeps earlier images. */
    void run(UUID jobId, String stylePrompt) {
        PortraitJob job = jobs.findById(jobId).orElseThrow();
        job.setStatus(JobStatus.RUNNING);
        jobs.save(job);
        List<UUID> outputs = new ArrayList<>();
        try {
            if (properties.getAiTenantId() == null) {
                throw new IllegalStateException("AI portraits are not switched on yet (invitation.ai-tenant-id is not set)");
            }
            List<String> faces = Arrays.stream(job.getSourceMediaIds().split(","))
                    .map(id -> media.require(job.getInvitationId(), UUID.fromString(id)))
                    .map(media::dataUri).toList();
            for (int i = 0; i < properties.getPortraitsPerPack(); i++) {
                String prompt = "Using the people in the reference photo(s), keep their exact faces, skin tone and features: "
                        + stylePrompt + ". " + FRAMINGS[i % FRAMINGS.length]
                        + ". Tasteful, flattering, wedding-appropriate, no text, no watermark.";
                LlmGatewayChatResponse response = llmGateway.chat(properties.getAiTenantId().toString(),
                        "invite-portrait-" + jobId + "-" + i,
                        new LlmGatewayChatRequest(properties.getPortraitModel(),
                                List.of(new LlmGatewayMessage("user", prompt, faces)),
                                Map.of("response_format", "image", "aspect_ratio", "3:4"), null, null));
                Decoded image = decode(response);
                outputs.add(media.storeGenerated(job.getInvitationId(), MediaKind.PORTRAIT, image.bytes(), image.contentType()).getId());
                job.setOutputMediaIds(String.join(",", outputs.stream().map(UUID::toString).toList()));
                jobs.save(job);
            }
            job.setStatus(JobStatus.DONE);
        } catch (Exception ex) {
            log.warn("Invitation portrait job {} failed after {} images", jobId, outputs.size(), ex);
            job.setStatus(outputs.isEmpty() ? JobStatus.FAILED : JobStatus.DONE);
            job.setError(outputs.isEmpty() ? "We could not make the portraits; the amount is back in your wallet."
                    : "Only " + outputs.size() + " of " + properties.getPortraitsPerPack() + " portraits could be made.");
            if (outputs.isEmpty() && job.getChargeEntryId() != null) wallet.refund(job.getChargeEntryId(), "Portraits failed");
        }
        job.setFinishedAt(OffsetDateTime.now(clock));
        jobs.save(job);
    }

    private PortraitJobView view(PortraitJob j) {
        List<com.dalai.llama.preprod.invitation.dto.InvitationDtos.MediaView> outputs = j.getOutputMediaIds() == null ? List.of()
                : Arrays.stream(j.getOutputMediaIds().split(",")).filter(s -> !s.isBlank())
                .map(id -> media.view(media.require(j.getInvitationId(), UUID.fromString(id)))).toList();
        return new PortraitJobView(j.getId(), j.getStyleCode(), j.getStatus(), outputs, j.getError(), j.getCreatedAt(), j.getFinishedAt());
    }

    private void runAfterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    executor.submit(task);
                }
            });
        } else {
            executor.submit(task);
        }
    }

    private static Decoded decode(LlmGatewayChatResponse response) {
        String content = response == null ? null : response.response();
        if (content == null || !content.startsWith("data:")) {
            throw new IllegalStateException("The image model returned no image");
        }
        String type = content.substring(5, content.indexOf(';'));
        return new Decoded(Base64.getDecoder().decode(content.substring(content.indexOf(',') + 1)), type);
    }

    private record Decoded(byte[] bytes, String contentType) {}
}
