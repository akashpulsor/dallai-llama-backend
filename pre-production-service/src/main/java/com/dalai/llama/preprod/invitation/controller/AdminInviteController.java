package com.dalai.llama.preprod.invitation.controller;

import com.dalai.llama.preprod.invitation.dto.AdminDtos.CreditRequest;
import com.dalai.llama.preprod.invitation.dto.AdminDtos.DecideRechargeRequest;
import com.dalai.llama.preprod.invitation.dto.AdminDtos.TakedownRequest;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.InvitationSummaryView;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.ReviewRequest;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.TemplateView;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.VideoJobView;
import com.dalai.llama.preprod.invitation.dto.WalletDtos.WalletEntryView;
import com.dalai.llama.preprod.invitation.service.AdminInviteService;
import com.dalai.llama.preprod.invitation.service.TemplateService;
import com.dalai.llama.preprod.invitation.service.VideoService;
import com.dalai.llama.preprod.invitation.service.WalletService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/** Ops. Mesh-internal only (/api/v1/internal is never published through the gateway). */
@RestController
@RequestMapping("/api/v1/internal/invites/admin")
public class AdminInviteController {

    private final AdminInviteService admin;
    private final WalletService wallet;
    private final TemplateService templates;
    private final VideoService videos;

    public AdminInviteController(AdminInviteService admin, WalletService wallet, TemplateService templates, VideoService videos) {
        this.admin = admin;
        this.wallet = wallet;
        this.templates = templates;
        this.videos = videos;
    }

    @GetMapping("/invitations")
    public ResponseEntity<List<InvitationSummaryView>> invitations(@RequestParam(defaultValue = "50") int limit) {
        return ResponseEntity.ok(admin.recent(limit));
    }

    @PostMapping("/invitations/{id}/takedown")
    public ResponseEntity<Void> takedown(@PathVariable UUID id, @Valid @RequestBody TakedownRequest r) {
        admin.takeDown(id, r.reason());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/recharges")
    public ResponseEntity<List<WalletEntryView>> pendingRecharges() {
        return ResponseEntity.ok(wallet.pendingRecharges());
    }

    @PostMapping("/recharges/{entryId}/decide")
    public ResponseEntity<WalletEntryView> decide(@PathVariable UUID entryId, @Valid @RequestBody DecideRechargeRequest r) {
        return ResponseEntity.ok(wallet.decideRecharge(entryId, r.approve(), r.note()));
    }

    @PostMapping("/credits")
    public ResponseEntity<WalletEntryView> credit(@Valid @RequestBody CreditRequest r) {
        return ResponseEntity.ok(admin.credit(r.email(), r.amountPaise(), r.reference(), r.note()));
    }

    @GetMapping("/templates/in-review")
    public ResponseEntity<List<TemplateView>> inReview() {
        return ResponseEntity.ok(templates.inReview());
    }

    @PostMapping("/templates/{code}/review")
    public ResponseEntity<TemplateView> review(@PathVariable String code, @Valid @RequestBody ReviewRequest r) {
        return ResponseEntity.ok(templates.review(code, r.approve()));
    }

    @GetMapping("/videos/open")
    public ResponseEntity<List<VideoJobView>> openVideos() {
        return ResponseEntity.ok(videos.open());
    }

    @PostMapping(value = "/videos/{jobId}/output", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<VideoJobView> attachVideo(@PathVariable UUID jobId, @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(videos.attach(jobId, file));
    }

    @PostMapping("/videos/{jobId}/reject")
    public ResponseEntity<VideoJobView> rejectVideo(@PathVariable UUID jobId, @Valid @RequestBody TakedownRequest r) {
        return ResponseEntity.ok(videos.reject(jobId, r.reason()));
    }
}
