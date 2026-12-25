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
            "image/jpeg", "jpg", "image/png", "png", "image/webp", "webp", "video/mp4", "mp4",
            "audio/mpeg", "mp3", "audio/mp4", "m4a", "audio/x-m4a", "m4a", "audio/wav", "wav", "audio/aac", "aac", "audio/ogg", "ogg");
    private static final long MAX_MUSIC_BYTES = 15L * 1024 * 1024;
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

    /** The card's song: their own audio file. One per card; a new one replaces the old. */
    @Transactional
    public MediaView uploadMusic(UUID invitationId, MultipartFile file) {
        String contentType = audioType(file.getContentType());
        if (file.getSize() > MAX_MUSIC_BYTES) {
            throw InvitationException.badRequest("TOO_BIG", "A song can be at most 15 MB");
        }
        try (InputStream in = file.getInputStream()) {
            return replaceMusic(invitationId, in, file.getSize(), contentType);
        } catch (java.io.IOException e) {
            throw InvitationException.badRequest("BAD_FILE", "Could not read the upload");
        }
    }

    /** The card's song from an AI music generation: copied into the card's own storage, so the card
     * never depends on the provider's link. Only the music provider's file host is accepted. */
    @Transactional
    public MediaView importMusic(UUID invitationId, String sourceUrl) {
        java.net.URI uri = musicSource(sourceUrl);
        try {
            java.net.http.HttpResponse<byte[]> res = java.net.http.HttpClient.newBuilder()
                    .connectTimeout(java.time.Duration.ofSeconds(10)).followRedirects(java.net.http.HttpClient.Redirect.NEVER).build()
                    .send(java.net.http.HttpRequest.newBuilder(uri).timeout(java.time.Duration.ofSeconds(60)).GET().build(),
                            java.net.http.HttpResponse.BodyHandlers.ofByteArray());
            if (res.statusCode() != 200) throw InvitationException.upstream("Could not fetch the music, please try again");
            byte[] bytes = res.body();
            if (bytes.length > MAX_MUSIC_BYTES) throw InvitationException.badRequest("TOO_BIG", "A song can be at most 15 MB");
            String type = audioType(res.headers().firstValue("content-type").orElse("audio/mpeg"));
            return replaceMusic(invitationId, new ByteArrayInputStream(bytes), bytes.length, type);
        } catch (java.io.IOException e) {
            throw InvitationException.upstream("Could not fetch the music, please try again");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw InvitationException.upstream("Could not fetch the music, please try again");
        }
    }

    /** The card's song from bytes already here (an AI song that came back as data). */
    @Transactional
    public MediaView storeMusic(UUID invitationId, byte[] bytes, String contentType) {
        if (bytes.length > MAX_MUSIC_BYTES) throw InvitationException.badRequest("TOO_BIG", "A song can be at most 15 MB");
        return replaceMusic(invitationId, new ByteArrayInputStream(bytes), bytes.length, audioType(contentType));
    }

    @Transactional
    public void removeMusic(UUID invitationId) {
        media.findByInvitationIdOrderByKindAscSortOrderAscCreatedAtAsc(invitationId).stream()
                .filter(m -> m.getKind() == MediaKind.MUSIC).forEach(m -> delete(invitationId, m.getId()));
    }

    private MediaView replaceMusic(UUID invitationId, InputStream in, long size, String contentType) {
        removeMusic(invitationId);
        return view(media.save(store(invitationId, MediaKind.MUSIC, in, size, contentType)));
    }

    static String audioType(String contentType) {
        String type = contentType == null ? "" : contentType.split(";")[0].trim().toLowerCase(java.util.Locale.ROOT);
        if (!type.startsWith("audio/") || !EXTENSIONS.containsKey(type)) {
            throw InvitationException.badRequest("BAD_FILE", "Upload an MP3, M4A, WAV, AAC or OGG song");
        }
        return type;
    }

    /** https on fal.media (where the AI music model leaves its files), nothing else: the server
     * fetches this URL, so it must never be steerable to an internal address. */
    static java.net.URI musicSource(String url) {
        try {
            java.net.URI uri = new java.net.URI(url == null ? "" : url.trim());
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(java.util.Locale.ROOT);
            if ("https".equals(uri.getScheme()) && uri.getPort() == -1 && (host.equals("fal.media") || host.endsWith(".fal.media"))) return uri;
        } catch (java.net.URISyntaxException ignored) {
            // falls through to the refusal below
        }
        throw InvitationException.badRequest("BAD_URL", "That music link can't be used");
    }

    /** Where a card video's MP4 goes: under the invitation's own prefix, a new key per render. */
    public String cardVideoKey(UUID invitationId, UUID renderId) {
        return "%s/%s/card-video/%s.mp4".formatted(properties.getMediaPrefix(), invitationId, renderId);
    }

    public String bucket() {
        return bucket;
    }

    /** A browser-usable link to an object this service wrote outside InviteMedia (a card video),
     * saved as {@code fileName} when downloaded; a video element still plays it. */
    public String presignDownload(String objectKey, String fileName, int hours) {
        try {
            return publicMinio.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET).bucket(bucket).object(objectKey).expiry(hours, TimeUnit.HOURS)
                    .extraQueryParams(Map.of("response-content-disposition", "attachment; filename=\"" + fileName + "\"")).build());
        } catch (Exception e) {
            log.warn("Could not presign {}", objectKey, e);
            return null;
        }
    }

    /** A short link to play a file in the page (not as a download). */
    public String presignWatch(String objectKey, int hours) {
        try {
            return publicMinio.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET).bucket(bucket).object(objectKey).expiry(hours, TimeUnit.HOURS)
                    .extraQueryParams(Map.of("response-content-disposition", "inline")).build());
        } catch (Exception e) {
            log.warn("Could not presign {}", objectKey, e);
            return null;
        }
    }

    /** The card's song, if it has one. */
    @Transactional(readOnly = true)
    public java.util.Optional<InviteMedia> music(UUID invitationId) {
        return list(invitationId).stream().filter(m -> m.getKind() == MediaKind.MUSIC).findFirst();
    }

    /** A link to a stored media file for a server (post-production), not a browser: the internal endpoint. */
    public String internalUrl(InviteMedia m, int hours) {
        try {
            return minio.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET).bucket(m.getBucket()).object(m.getObjectKey()).expiry(hours, TimeUnit.HOURS).build());
        } catch (Exception e) {
            log.warn("Could not presign invitation media {}", m.getId(), e);
            return null;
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

    /** A browser link to the file, valid for a week (couples' cards and the ops dashboard). */
    String url(InviteMedia m) {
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
