package com.dalai.llama.postprod.controller;

import com.dalai.llama.postprod.domain.entity.SectionEdit;
import com.dalai.llama.postprod.dto.SectionEditView;
import com.dalai.llama.postprod.service.CreatorVideoEntitlementClient;
import com.dalai.llama.postprod.service.PostProductionException;
import com.dalai.llama.postprod.service.clip.SectionEditService;
import com.dalai.llama.postprod.web.TenantContext;
import com.dalai.llama.postprod.web.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * The AI editor's "edit the selected part" with Kling O3 Pro. The POST stores the section and queues
 * the edit, returning at once; the editor polls the GET until the edited section is ready.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/v1/post-production/section-edits")
public class SectionEditController {

    private final SectionEditService sectionEditService;
    private final CreatorVideoEntitlementClient entitlementClient;

    @PostMapping(consumes = "multipart/form-data")
    public ResponseEntity<SectionEditView> request(
            @RequestPart("file") MultipartFile section,
            @RequestPart(value = "referenceImages", required = false) List<MultipartFile> referenceImages,
            @RequestParam("prompt") String prompt,
            @RequestParam(value = "keepAudio", defaultValue = "true") boolean keepAudio,
            @RequestParam(value = "startSeconds", required = false) BigDecimal startSeconds,
            @RequestParam(value = "endSeconds", required = false) BigDecimal endSeconds,
            @RequestParam(value = "projectId", required = false) UUID projectId) {
        TenantContext ctx = TenantContextHolder.get();
        entitlementClient.require(ctx.tenantId(), entitlementClient.get(ctx.tenantId()).editsEnabled(), "AI edits");
        SectionEdit edit = sectionEditService.request(ctx.tenantId(), ctx.userId(), projectId, section,
                referenceImages, prompt, keepAudio, startSeconds, endSeconds);
        return ResponseEntity.ok(SectionEditView.of(edit, null));
    }

    @GetMapping("/{editId}")
    public ResponseEntity<SectionEditView> get(@PathVariable UUID editId) {
        UUID tenantId = TenantContextHolder.get().tenantId();
        SectionEdit edit = sectionEditService.find(tenantId, editId)
                .orElseThrow(() -> PostProductionException.notFound("No such edit"));
        return ResponseEntity.ok(SectionEditView.of(edit, sectionEditService.resultUrl(edit)));
    }
}
