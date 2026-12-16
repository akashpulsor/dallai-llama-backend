package com.dalai.llama.preprod.controller;

import com.dalai.llama.preprod.dto.SetSceneLookRequest;
import com.dalai.llama.preprod.service.PreProductionException;
import com.dalai.llama.preprod.service.SceneLookService;
import com.dalai.llama.preprod.service.SceneLookService.SceneLookView;
import com.dalai.llama.preprod.service.SceneOutfitPhotoService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/** How each scene of a film must look -- every person's outfit and the moment's details -- as planned,
 * and a creator's own word on any of it, in words or as an outfit photo. */
@RestController
public class SceneLookController extends BaseController {

    private final SceneLookService sceneLookService;
    private final SceneOutfitPhotoService outfitPhotoService;

    public SceneLookController(SceneLookService sceneLookService, SceneOutfitPhotoService outfitPhotoService) {
        this.sceneLookService = sceneLookService;
        this.outfitPhotoService = outfitPhotoService;
    }

    @GetMapping("/v1/projects/{projectId}/scene-looks")
    public ResponseEntity<List<SceneLookView>> list(@PathVariable UUID projectId) {
        return ResponseEntity.ok(outfitPhotoService.view(tenant().tenantId(), projectId));
    }

    @PutMapping("/v1/projects/{projectId}/scene-looks")
    public ResponseEntity<List<SceneLookView>> set(@PathVariable UUID projectId, @RequestBody SetSceneLookRequest request) {
        if (request == null || request.sceneId() == null) throw PreProductionException.badRequest("sceneId is required");
        sceneLookService.set(tenant().tenantId(), projectId, request.sceneId(), request.characterId(), request.value());
        return ResponseEntity.ok(outfitPhotoService.view(tenant().tenantId(), projectId));
    }

    @PostMapping(path = "/v1/projects/{projectId}/scene-looks/outfit-photo", consumes = "multipart/form-data")
    public ResponseEntity<List<SceneLookView>> uploadOutfitPhoto(@PathVariable UUID projectId,
                                                                 @RequestParam("sceneId") UUID sceneId,
                                                                 @RequestParam("characterId") UUID characterId,
                                                                 @RequestParam("file") MultipartFile file) {
        outfitPhotoService.upload(tenant().tenantId(), projectId, sceneId, characterId, file);
        return ResponseEntity.ok(outfitPhotoService.view(tenant().tenantId(), projectId));
    }

    @DeleteMapping("/v1/projects/{projectId}/scene-looks/outfit-photo")
    public ResponseEntity<List<SceneLookView>> deleteOutfitPhoto(@PathVariable UUID projectId,
                                                                 @RequestParam("sceneId") UUID sceneId,
                                                                 @RequestParam("characterId") UUID characterId) {
        outfitPhotoService.delete(tenant().tenantId(), projectId, sceneId, characterId);
        return ResponseEntity.ok(outfitPhotoService.view(tenant().tenantId(), projectId));
    }
}
