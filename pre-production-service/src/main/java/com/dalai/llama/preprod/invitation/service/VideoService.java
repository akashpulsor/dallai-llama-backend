package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import com.dalai.llama.preprod.invitation.domain.JobStatus;
import com.dalai.llama.preprod.invitation.domain.MediaKind;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteMedia;
import com.dalai.llama.preprod.invitation.domain.entity.InviteTemplate;
import com.dalai.llama.preprod.invitation.domain.entity.VideoJob;
import com.dalai.llama.preprod.invitation.domain.entity.WalletEntry;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.VideoJobView;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.VideoRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.repository.VideoJobRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Invitation videos. Ordering charges the wallet and queues the job; for now our studio team (or
 * a creator) makes the video from the template and attaches it through the ops endpoint, and a
 * rejected job is refunded. Automatic rendering through post-production's Kafka render queue
 * replaces the manual step later without changing this API.
 */
@Service
public class VideoService {

    private final VideoJobRepository jobs;
    private final InvitationService invitations;
    private final TemplateService templates;
    private final MediaService media;
    private final WalletService wallet;
    private final InvitationProperties properties;
    private final InvitationRepository invitationRows;
    private final InviteAccountRepository accounts;
    private final InviteMailer mailer;
    private final Clock clock;

    public VideoService(VideoJobRepository jobs, InvitationService invitations,
                        TemplateService templates, MediaService media, WalletService wallet,
                        InvitationProperties properties, InvitationRepository invitationRows, InviteAccountRepository accounts,
                        InviteMailer mailer, @Qualifier("invitationClock") Clock clock) {
        this.invitationRows = invitationRows;
        this.accounts = accounts;
        this.mailer = mailer;
        this.jobs = jobs;
        this.invitations = invitations;
        this.templates = templates;
        this.media = media;
        this.wallet = wallet;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public VideoJobView order(UUID accountId, UUID invitationId, VideoRequest r) {
        Invitation inv = invitations.requireEditable(accountId, invitationId);
        InviteTemplate template = templates.requireLive(r.templateCode(), TemplateKind.VIDEO);
        long price = properties.priceOf(ChargeAction.VIDEO) + template.getPricePaise();
        // The couple pays, also when their creator orders it for them.
        WalletEntry charge = wallet.charge(inv.getAccountId(), ChargeAction.VIDEO, price, inv.getId(), "video:" + r.idempotencyKey(),
                template.getName() + " video").orElse(null);
        VideoJob job = new VideoJob();
        job.setInvitationId(inv.getId());
        job.setTemplateCode(template.getCode());
        job.setStatus(JobStatus.QUEUED);
        job.setCostPaise(price);
        job.setChargeEntryId(charge == null ? null : charge.getId());
        job.setCreatedAt(OffsetDateTime.now(clock));
        jobs.save(job);
        tellOurTeam(inv, template, job);
        return view(job);
    }

    /** A video bought with the card (already paid at checkout): queue it for our team, due in videoHours. */
    @Transactional
    public VideoJob queueWithCard(Invitation inv, String templateCode, long paidPaise) {
        InviteTemplate template = templates.requireLive(templateCode, TemplateKind.VIDEO);
        VideoJob job = new VideoJob();
        job.setInvitationId(inv.getId());
        job.setTemplateCode(template.getCode());
        job.setStatus(JobStatus.QUEUED);
        job.setCostPaise(paidPaise);
        job.setCreatedAt(OffsetDateTime.now(clock));
        jobs.save(job);
        tellOurTeam(inv, template, job);
        return job;
    }

    private void tellOurTeam(Invitation inv, InviteTemplate template, VideoJob job) {
        List<String> photos = media.list(inv.getId()).stream()
                .filter(m -> m.getKind() == MediaKind.COUPLE || m.getKind() == MediaKind.MEMORY || m.getKind() == MediaKind.PORTRAIT)
                .map(m -> media.view(m).url()).toList();
        mailer.sendVideoToMake(properties.getOpsEmail(), MemberService.couple(inv), template.getName(), job.getId(), inv.getId(),
                invitations.url(inv), photos, dueAt(job));
    }

    public OffsetDateTime dueAt(VideoJob job) {
        return job.getCreatedAt().plusHours(properties.getVideoHours());
    }

    @Transactional(readOnly = true)
    public List<VideoJobView> list(UUID accountId, UUID invitationId) {
        Invitation inv = invitations.requireAccess(accountId, invitationId);
        return jobs.findByInvitationIdOrderByCreatedAtDesc(inv.getId()).stream().map(this::view).toList();
    }

    // ---- ops -----------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<VideoJobView> open() {
        return jobs.findAll().stream().filter(j -> j.getStatus() == JobStatus.QUEUED || j.getStatus() == JobStatus.RUNNING)
                .map(this::view).toList();
    }

    @Transactional
    public VideoJobView attach(UUID jobId, MultipartFile file) {
        VideoJob job = requireOpen(jobId);
        if (!"video/mp4".equals(file.getContentType())) {
            throw InvitationException.badRequest("BAD_FILE", "Attach an MP4 video");
        }
        try {
            InviteMedia out = media.storeGenerated(job.getInvitationId(), MediaKind.VIDEO, file.getBytes(), "video/mp4");
            job.setOutputMediaId(out.getId());
        } catch (IOException e) {
            throw InvitationException.badRequest("BAD_FILE", "Could not read the video");
        }
        job.setStatus(JobStatus.DONE);
        job.setFinishedAt(OffsetDateTime.now(clock));
        VideoJobView done = view(jobs.save(job));
        invitationRows.findById(job.getInvitationId()).ifPresent(inv -> accounts.findById(inv.getAccountId())
                .filter(a -> !a.isGuest() && a.getCreatorUserId() == null && a.getEmail() != null)
                .ifPresent(a -> mailer.sendVideoReady(a.getEmail(), MemberService.couple(inv), invitations.url(inv))));
        return done;
    }

    @Transactional
    public VideoJobView reject(UUID jobId, String reason) {
        VideoJob job = requireOpen(jobId);
        job.setStatus(JobStatus.FAILED);
        job.setError(reason + " The amount is back in your wallet.");
        job.setFinishedAt(OffsetDateTime.now(clock));
        if (job.getChargeEntryId() != null) wallet.refund(job.getChargeEntryId(), "Video not made: " + reason);
        return view(jobs.save(job));
    }

    private VideoJob requireOpen(UUID jobId) {
        VideoJob job = jobs.findById(jobId).orElseThrow(() -> InvitationException.notFound("Video job"));
        if (job.getStatus() == JobStatus.DONE || job.getStatus() == JobStatus.FAILED) {
            throw InvitationException.conflict("CLOSED", "This video job is already finished");
        }
        return job;
    }

    private VideoJobView view(VideoJob j) {
        return new VideoJobView(j.getId(), j.getTemplateCode(), j.getStatus(),
                j.getOutputMediaId() == null ? null : media.view(media.require(j.getInvitationId(), j.getOutputMediaId())),
                j.getError(), j.getCreatedAt(), j.getFinishedAt());
    }
}
