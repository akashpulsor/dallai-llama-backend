package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.MediaKind;
import com.dalai.llama.preprod.invitation.domain.entity.InviteMedia;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.MediaView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InviteMediaRepository;
import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.http.Method;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Photos and generated media of an invitation, stored in the service's existing MinIO bucket under
 * their own prefix. Couples see them through presigned URLs, never a public bucket. */
@Slf4j
@Service
public class MediaService {

    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", "jpg", "image/png", "png", "image/webp", "webp", "video/mp4", "mp4");
    private static final EnumSet<MediaKind> UPLOADABLE = EnumSet.of(MediaKind.COUPLE, MediaKind.MEMORY);
    private static final int URL_DAYS = 7; // MinIO's maximum presign lifetime

    private final InviteMediaRepository media;
    private final MinioClient minio;
    private final MinioClient publicMinio;
    private final InvitationProperties properties;
    private final String bucket;
    private final Clock clock;

    public MediaService(InviteMediaRepository media,
                        @Qualifier("minioClient") MinioClient minio,
                        @Qualifier("publicMinioClient") MinioClient publicMinio,
                        InvitationProperties properties,
                        @Value("${pre-production.minio.bucket}") String bucket,
                        @Qualifier("invitationClock") Clock clock) {
        this.media = media;
        this.minio = minio;
        this.publicMinio = publicMinio;
        this.properties = properties;
        this.bucket = bucket;
        this.clock = clock;
    }

    @Transactional
    public MediaView upload(UUID invitationId, MediaKind kind, MultipartFile file, String caption, boolean faceConsent) {
        if (!UPLOADABLE.contains(kind)) {
            throw InvitationException.badRequest("BAD_KIND", "Only COUPLE or MEMORY photos can be uploaded");
        }
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/") || !EXTENSIONS.containsKey(contentType)) {
            throw InvitationException.badRequest("BAD_FILE", "Upload a JPG, PNG or WEBP photo");
        }
        if (file.getSize() > properties.getMaxPhotoBytes()) {
            throw InvitationException.badRequest("TOO_BIG", "A photo can be at most " + properties.getMaxPhotoBytes() / (1024 * 1024) + " MB");
        }
        if (media.countByInvitationIdAndKindIn(invitationId, UPLOADABLE) >= properties.getMaxPhotos()) {
            throw InvitationException.badRequest("TOO_MANY", "An invitation can have at most " + properties.getMaxPhotos() + " photos");
        }
        try (InputStream in = file.getInputStream()) {
            InviteMedia saved = store(invitationId, kind, in, file.getSize(), contentType);
            saved.setCaption(caption);
            if (faceConsent) saved.setConsentAt(OffsetDateTime.now(clock));
            return view(media.save(saved));
        } catch (java.io.IOException e) {
            throw InvitationException.badRequest("BAD_FILE", "Could not read the upload");
        }
    }

    /** Stores bytes produced by a job (AI portrait, rendered video). */
    @Transactional
    public InviteMedia storeGenerated(UUID invitationId, MediaKind kind, byte[] bytes, String contentType) {
        return media.save(store(invitationId, kind, new ByteArrayInputStream(bytes), bytes.length, contentType));
    }

    private InviteMedia store(UUID invitationId, MediaKind kind, InputStream in, long size, String contentType) {
        String ext = EXTENSIONS.getOrDefault(contentType, "bin");
        String key = "%s/%s/%s/%s.%s".formatted(properties.getMediaPrefix(), invitationId, kind.name().toLowerCase(), UUID.randomUUID(), ext);
        try {
            minio.putObject(PutObjectArgs.builder().bucket(bucket).object(key).stream(in, size, -1).contentType(contentType).build());
        } catch (Exception e) {
            throw InvitationException.upstream("Could not save the file, please try again");
        }
        InviteMedia m = new InviteMedia();
        m.setInvitationId(invitationId);
        m.setKind(kind);
        m.setBucket(bucket);
        m.setObjectKey(key);
        m.setContentType(contentType);
        m.setSizeBytes(size);
        m.setSortOrder((int) media.countByInvitationIdAndKindIn(invitationId, EnumSet.of(kind)));
        m.setCreatedAt(OffsetDateTime.now(clock));
        return m;
    }

    @Transactional
    public void delete(UUID invitationId, UUID mediaId) {
        InviteMedia m = require(invitationId, mediaId);
        media.delete(m);
        try {
            minio.removeObject(RemoveObjectArgs.builder().bucket(m.getBucket()).object(m.getObjectKey()).build());
        } catch (Exception e) {
            log.warn("Could not remove invitation media object {}", m.getObjectKey(), e);
        }
    }

    @Transactional
    public void recordConsent(InviteMedia m) {
        if (m.getConsentAt() == null) {
            m.setConsentAt(OffsetDateTime.now(clock));
            media.save(m);
        }
    }

    @Transactional(readOnly = true)
    public InviteMedia require(UUID invitationId, UUID mediaId) {
        return media.findById(mediaId)
                .filter(m -> m.getInvitationId().equals(invitationId))
                .orElseThrow(() -> InvitationException.notFound("Photo"));
    }

    @Transactional(readOnly = true)
    public List<InviteMedia> list(UUID invitationId) {
        return media.findByInvitationIdOrderByKindAscSortOrderAscCreatedAtAsc(invitationId);
    }

    /** data: URI of a stored photo, for sending to the image model as an identity reference. */
    public String dataUri(InviteMedia m) {
        try (InputStream in = minio.getObject(GetObjectArgs.builder().bucket(m.getBucket()).object(m.getObjectKey()).build())) {
            return "data:" + m.getContentType() + ";base64," + Base64.getEncoder().encodeToString(in.readAllBytes());
        } catch (Exception e) {
            throw InvitationException.upstream("Could not read the photo");
        }
    }

    public MediaView view(InviteMedia m) {
        return new MediaView(m.getId(), m.getKind(), url(m), m.getCaption(), m.getSortOrder());
    }

    private String url(InviteMedia m) {
        try {
            return publicMinio.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET).bucket(m.getBucket()).object(m.getObjectKey())
                    .expiry(URL_DAYS, TimeUnit.DAYS).build());
        } catch (Exception e) {
            log.warn("Could not presign invitation media {}", m.getId(), e);
            return null;
        }
    }
}
