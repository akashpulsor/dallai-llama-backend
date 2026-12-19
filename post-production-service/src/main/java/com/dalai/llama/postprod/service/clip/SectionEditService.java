package com.dalai.llama.postprod.service.clip;

import com.dalai.llama.postprod.domain.entity.FilmRenderStatus;
import com.dalai.llama.postprod.domain.entity.SectionEdit;
import com.dalai.llama.postprod.kafka.SectionEditRequestedEvent;
import com.dalai.llama.postprod.kafka.SectionEditRequestedPublisher;
import com.dalai.llama.postprod.repository.SectionEditRepository;
import com.dalai.llama.postprod.service.PostProductionException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * The AI editor's "edit the selected part": the creator selects a section of a clip on the timeline,
 * describes the change, and Kling O3 Pro returns that section edited, for the editor to patch in.
 *
 * <p>Queued: {@link #request} stores the section (already cut by the editor) and its reference images
 * and publishes; the consumer calls {@link #edit}, which enlarges a small section to Kling's 720 px
 * minimum, sends it, and stores the result. A Kling edit runs for minutes, never on a request thread.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SectionEditService {

    static final long MAX_SECTION_BYTES = 200L * 1024 * 1024;
    static final long MAX_IMAGE_BYTES = 15L * 1024 * 1024;
    static final int MAX_PROMPT_CHARS = 2500;
    /** The editor's cut lands a frame either side of the selection. */
    static final double LENGTH_TOLERANCE = 0.15;

    private final SectionEditRepository edits;
    private final ClipObjectStore objectStore;
    private final FfmpegClipProcessor ffmpeg;
    private final ShotClipVersionService clipVersions;
    private final KlingSectionEditor kling;
    private final SectionEditRequestedPublisher publisher;

    @Transactional
    public SectionEdit request(UUID tenantId, UUID userId, UUID projectId, MultipartFile section,
                               List<MultipartFile> referenceImages, String prompt, boolean keepAudio,
                               BigDecimal startSeconds, BigDecimal endSeconds) {
        List<MultipartFile> images = referenceImages == null ? List.of()
                : referenceImages.stream().filter(f -> f != null && !f.isEmpty()).toList();
        validate(section, images, prompt, startSeconds, endSeconds);

        UUID editId = UUID.randomUUID();
        String sectionKey = "section-edits/%s/section.mp4".formatted(editId);
        upload(section, sectionKey, "video/mp4");
        List<String> imageKeys = new ArrayList<>();
        for (int i = 0; i < images.size(); i++) {
            MultipartFile image = images.get(i);
            String key = "section-edits/%s/image-%d%s".formatted(editId, i + 1, imageExtension(image.getContentType()));
            upload(image, key, image.getContentType() == null ? "image/png" : image.getContentType());
            imageKeys.add(key);
        }

        SectionEdit edit = edits.save(SectionEdit.builder()
                .editId(editId)
                .tenantId(tenantId)
                .projectId(projectId)
                .createdBy(userId)
                .status(FilmRenderStatus.QUEUED)
                .model(kling.model())
                .prompt(prompt.trim())
                .keepAudio(keepAudio)
                .startSeconds(startSeconds)
                .endSeconds(endSeconds)
                .bucket(objectStore.bucket())
                .sectionObjectKey(sectionKey)
                .referenceObjectKeys(imageKeys.isEmpty() ? null : String.join(",", imageKeys))
                .createdAt(OffsetDateTime.now())
                .build());
        // After commit, for the reason FilmAssemblyService.request gives: before it, the consumer can
        // look the edit up on its own connection and not find it.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    publisher.publish(new SectionEditRequestedEvent(editId, tenantId.toString()));
                    log.info("Queued a section edit editId={} images={}", editId, imageKeys.size());
                } catch (RuntimeException ex) {
                    log.warn("Could not queue the section edit editId={}: {}", editId, ex.getMessage());
                    fail(editId, "Could not queue the edit: " + ex.getMessage());
                }
            }
        });
        return edit;
    }

    public Optional<SectionEdit> find(UUID tenantId, UUID editId) {
        return edits.findByEditIdAndTenantId(editId, tenantId);
    }

    /** A link to the edited section, once there is one. */
    public String resultUrl(SectionEdit edit) {
        return edit.getResultObjectKey() == null ? null : objectStore.presignedUrl(edit.getBucket(), edit.getResultObjectKey());
    }

    /** The consumer's work. Failures are recorded on the edit, never thrown back into Kafka. */
    public void edit(UUID editId) {
        SectionEdit edit = edits.findById(editId).orElse(null);
        if (edit == null || edit.getStatus().isTerminal()) {
            log.info("Skipping section edit editId={} -- unknown or already finished", editId);
            return;
        }
        markProcessing(editId);
        Path workDir = ffmpeg.createWorkDir("section-edit-" + editId);
        try {
            Path section = workDir.resolve("section.mp4");
            objectStore.download(edit.getBucket(), edit.getSectionObjectKey(), section);
            ClipProbe probe = ffmpeg.probe(section);
            double seconds = checkedLength(probe);
            String sectionKey = edit.getSectionObjectKey();
            int[] size = sizeForKling(probe.width(), probe.height());
            if (size != null) {
                Path enlarged = workDir.resolve("section-720.mp4");
                ffmpeg.scaleTo(section, size[0], size[1], enlarged);
                sectionKey = "section-edits/%s/section-720.mp4".formatted(editId);
                objectStore.upload(sectionKey, enlarged);
            }
            List<String> imageUrls = edit.referenceKeys().stream()
                    .map(key -> objectStore.presignedUrl(edit.getBucket(), key)).toList();
            String editedUrl = kling.edit(edit.getTenantId(), edit.getProjectId(),
                    objectStore.presignedUrl(edit.getBucket(), sectionKey), imageUrls,
                    edit.getPrompt(), edit.isKeepAudio(), seconds, "section-edit-" + editId);

            Path result = workDir.resolve("result.mp4");
            clipVersions.fetch(editedUrl, result);
            ClipProbe resultProbe = ffmpeg.probe(result);
            if (!resultProbe.isPlayable()) throw new ClipProcessingException("The edited section is not playable video");
            String resultKey = "section-edits/%s/result.mp4".formatted(editId);
            objectStore.upload(resultKey, result);
            complete(editId, resultKey, resultProbe.durationSeconds());
            log.info("Edited section editId={} seconds={}", editId, resultProbe.durationSeconds());
        } catch (RuntimeException ex) {
            log.warn("Section edit failed editId={}: {}", editId, ex.getMessage());
            fail(editId, ex.getMessage());
        } finally {
            ffmpeg.deleteQuietly(workDir);
        }
    }

    static void validate(MultipartFile section, List<MultipartFile> images, String prompt,
                         BigDecimal startSeconds, BigDecimal endSeconds) {
        if (section == null || section.isEmpty()) throw PostProductionException.badRequest("Select the part of the clip to edit");
        if (section.getSize() > MAX_SECTION_BYTES) throw PostProductionException.badRequest("The selected part must be 200 MB or smaller");
        if (prompt == null || prompt.isBlank()) throw PostProductionException.badRequest("Say what to change");
        if (prompt.length() > MAX_PROMPT_CHARS) throw PostProductionException.badRequest("Keep the instruction under 2,500 characters");
        if (images.size() > KlingSectionEditor.MAX_REFERENCE_IMAGES) {
            throw PostProductionException.badRequest("Use at most 4 reference images");
        }
        for (MultipartFile image : images) {
            if (image.getSize() > MAX_IMAGE_BYTES) throw PostProductionException.badRequest("Each reference image must be 15 MB or smaller");
        }
        if (startSeconds != null && endSeconds != null) {
            lengthWithinKlingLimits(endSeconds.subtract(startSeconds).doubleValue());
        }
    }

    private static void lengthWithinKlingLimits(double seconds) {
        if (seconds < KlingSectionEditor.MIN_SECONDS - LENGTH_TOLERANCE || seconds > KlingSectionEditor.MAX_SECONDS + LENGTH_TOLERANCE) {
            throw PostProductionException.badRequest("Select between 3 and 15 seconds: Kling edits sections of that length");
        }
    }

    private static double checkedLength(ClipProbe probe) {
        if (!probe.isPlayable()) throw new ClipProcessingException("The selected part is not playable video");
        double seconds = probe.durationSeconds().doubleValue();
        if (seconds < KlingSectionEditor.MIN_SECONDS - LENGTH_TOLERANCE || seconds > KlingSectionEditor.MAX_SECONDS + LENGTH_TOLERANCE) {
            throw new ClipProcessingException("The selected part is %.1f s; Kling edits 3 to 15 seconds".formatted(seconds));
        }
        return seconds;
    }

    /** The even size that brings the short side up to Kling's 720 px minimum, or null when it already is. */
    static int[] sizeForKling(Integer width, Integer height) {
        if (width == null || height == null || width <= 0 || height <= 0) {
            throw new ClipProcessingException("The selected part's size is unknown");
        }
        int shortSide = Math.min(width, height);
        if (shortSide >= KlingSectionEditor.MIN_SIDE) return null;
        double factor = (double) KlingSectionEditor.MIN_SIDE / shortSide;
        return new int[]{even(width * factor), even(height * factor)};
    }

    private static int even(double value) {
        int rounded = (int) Math.ceil(value);
        return rounded % 2 == 0 ? rounded : rounded + 1;
    }

    private void upload(MultipartFile file, String objectKey, String contentType) {
        Path workDir = ffmpeg.createWorkDir("section-upload");
        try {
            Path target = workDir.resolve("upload");
            file.transferTo(target);
            objectStore.upload(objectKey, target, contentType);
        } catch (IOException ex) {
            throw PostProductionException.badRequest("Could not read the uploaded file");
        } finally {
            ffmpeg.deleteQuietly(workDir);
        }
    }

    private static String imageExtension(String contentType) {
        String type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        if (type.contains("jpeg") || type.contains("jpg")) return ".jpg";
        if (type.contains("webp")) return ".webp";
        return ".png";
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markProcessing(UUID editId) {
        edits.findById(editId).ifPresent(e -> {
            e.setStatus(FilmRenderStatus.PROCESSING);
            edits.save(e);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void complete(UUID editId, String resultKey, BigDecimal seconds) {
        edits.findById(editId).ifPresent(e -> {
            e.setStatus(FilmRenderStatus.COMPLETED);
            e.setResultObjectKey(resultKey);
            e.setDurationSeconds(seconds == null ? null : seconds.setScale(3, RoundingMode.HALF_UP));
            e.setCompletedAt(OffsetDateTime.now());
            edits.save(e);
        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void fail(UUID editId, String reason) {
        edits.findById(editId).ifPresent(e -> {
            e.setStatus(FilmRenderStatus.FAILED);
            e.setLastError(reason);
            e.setCompletedAt(OffsetDateTime.now());
            edits.save(e);
        });
    }
}
