package com.dalai.llama.preprod.service;

import com.dalai.llama.preprod.service.SceneLookService.OutfitPhoto;
import com.dalai.llama.preprod.service.SceneLookService.SceneLookView;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.http.Method;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** A creator's outfit photo for one person in one scene: kept in object storage, its location on the
 * creator's scene-look row. The production stills of that scene are drawn wearing exactly it. */
@Slf4j
@Service
public class SceneOutfitPhotoService {

    private static final long MAX_FILE_BYTES = 15L * 1024 * 1024;

    private final SceneLookService sceneLookService;
    private final MinioClient minioClient;
    private final MinioClient publicMinioClient;
    private final String bucket;
    private final String castMediaPrefix;

    public SceneOutfitPhotoService(SceneLookService sceneLookService, MinioClient minioClient,
                                   @Qualifier("publicMinioClient") MinioClient publicMinioClient,
                                   @Value("${pre-production.minio.bucket}") String bucket,
                                   @Value("${pre-production.minio.cast-media-prefix}") String castMediaPrefix) {
        this.sceneLookService = sceneLookService;
        this.minioClient = minioClient;
        this.publicMinioClient = publicMinioClient;
        this.bucket = bucket;
        this.castMediaPrefix = castMediaPrefix;
    }

    /** The film's look as a creator sees it, each outfit photo with a link to show it. */
    public List<SceneLookView> view(UUID tenantId, UUID projectId) {
        return sceneLookService.view(tenantId, projectId).stream()
                .map(row -> row.outfitPhoto() == null ? row : row.withOutfitPhotoUrl(signedUrl(row.outfitPhoto())))
                .toList();
    }

    public void upload(UUID tenantId, UUID projectId, UUID sceneId, UUID characterId, MultipartFile file) {
        if (file == null || file.isEmpty()) throw PreProductionException.badRequest("Choose a photo of the outfit");
        if (file.getSize() > MAX_FILE_BYTES) throw PreProductionException.badRequest("The photo is over 15 MB");
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw PreProductionException.badRequest("The outfit must be a photo (JPG, PNG or WebP)");
        }
        String objectKey = "%s/outfits/%s/%s/%s".formatted(castMediaPrefix, projectId, sceneId, UUID.randomUUID());
        try {
            minioClient.putObject(PutObjectArgs.builder().bucket(bucket).object(objectKey)
                    .stream(file.getInputStream(), file.getSize(), -1).contentType(contentType).build());
        } catch (Exception ex) {
            throw PreProductionException.upstream("Could not store the outfit photo: " + ex.getMessage());
        }
        OutfitPhoto replaced;
        try {
            replaced = sceneLookService.setOutfitPhoto(tenantId, projectId, sceneId, characterId, new OutfitPhoto(bucket, objectKey));
        } catch (RuntimeException ex) {
            remove(new OutfitPhoto(bucket, objectKey));
            throw ex;
        }
        remove(replaced);
    }

    public void delete(UUID tenantId, UUID projectId, UUID sceneId, UUID characterId) {
        remove(sceneLookService.setOutfitPhoto(tenantId, projectId, sceneId, characterId, null));
    }

    /** Best effort: an orphaned object costs storage, never a creator's request. */
    private void remove(OutfitPhoto photo) {
        if (photo == null) return;
        try {
            minioClient.removeObject(RemoveObjectArgs.builder().bucket(photo.bucket()).object(photo.objectKey()).build());
        } catch (Exception ex) {
            log.warn("outfit photo not removed bucket={} key={} error={}", photo.bucket(), photo.objectKey(), ex.getMessage());
        }
    }

    private String signedUrl(OutfitPhoto photo) {
        try {
            return publicMinioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder().method(Method.GET)
                    .bucket(photo.bucket()).object(photo.objectKey()).expiry(1, TimeUnit.HOURS).build());
        } catch (Exception ex) {
            return null;
        }
    }
}
