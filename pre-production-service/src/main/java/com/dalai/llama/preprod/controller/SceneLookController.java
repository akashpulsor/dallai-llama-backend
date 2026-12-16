package com.dalai.llama.preprod.controller;

import com.dalai.llama.preprod.dto.SetSceneLookRequest;
import com.dalai.llama.preprod.service.PreProductionException;
import com.dalai.llama.preprod.service.SceneLookService;
import com.dalai.llama.preprod.service.SceneLookService.SceneLookView;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** How each scene of a film must look -- every person's outfit and the moment's details -- as planned,
 * and a creator's own word on any of it. */
@RestController
public class SceneLookController extends BaseController {

    private final SceneLookService sceneLookService;

    public SceneLookController(SceneLookService sceneLookService) {
        this.sceneLookService = sceneLookService;
    }

    @GetMapping("/v1/projects/{projectId}/scene-looks")
    public ResponseEntity<List<SceneLookView>> list(@PathVariable UUID projectId) {
        return ResponseEntity.ok(sceneLookService.view(tenant().tenantId(), projectId));
    }

    @PutMapping("/v1/projects/{projectId}/scene-looks")
    public ResponseEntity<List<SceneLookView>> set(@PathVariable UUID projectId, @RequestBody SetSceneLookRequest request) {
        if (request == null || request.sceneId() == null) throw PreProductionException.badRequest("sceneId is required");
        sceneLookService.set(tenant().tenantId(), projectId, request.sceneId(), request.characterId(), request.value());
        return ResponseEntity.ok(sceneLookService.view(tenant().tenantId(), projectId));
    }
}
