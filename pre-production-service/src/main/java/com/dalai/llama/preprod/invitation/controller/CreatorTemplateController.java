package com.dalai.llama.preprod.invitation.controller;

import com.dalai.llama.preprod.invitation.dto.StudioDtos.CreatorTemplateRequest;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.TemplateView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.service.TemplateService;
import com.dalai.llama.preprod.web.TenantContext;
import com.dalai.llama.preprod.web.TenantContextHolder;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Creators (signed in to the creator app as usual) publish their own invitation, portrait and
 * video templates. Read-only use of the service's existing tenant context; nothing in it changes. */
@RestController
@RequestMapping("/v1/invites/templates")
public class CreatorTemplateController {

    private final TemplateService templates;

    public CreatorTemplateController(TemplateService templates) {
        this.templates = templates;
    }

    private static UUID tenantId() {
        TenantContext context = TenantContextHolder.get();
        if (context == null || context.tenantId() == null) throw InvitationException.unauthorized("Missing X-Tenant-ID");
        return context.tenantId();
    }

    @GetMapping("/mine")
    public ResponseEntity<List<TemplateView>> mine() {
        return ResponseEntity.ok(templates.mine(tenantId()));
    }

    @PostMapping
    public ResponseEntity<TemplateView> create(@Valid @RequestBody CreatorTemplateRequest r) {
        return ResponseEntity.ok(templates.create(tenantId(), r));
    }

    @PutMapping("/{code}")
    public ResponseEntity<TemplateView> update(@PathVariable String code, @Valid @RequestBody CreatorTemplateRequest r) {
        return ResponseEntity.ok(templates.update(tenantId(), code, r));
    }

    @PostMapping("/{code}/submit")
    public ResponseEntity<TemplateView> submit(@PathVariable String code) {
        return ResponseEntity.ok(templates.submit(tenantId(), code));
    }
}
