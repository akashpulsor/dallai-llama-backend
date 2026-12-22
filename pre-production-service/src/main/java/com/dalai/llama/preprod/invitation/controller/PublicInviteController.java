package com.dalai.llama.preprod.invitation.controller;

import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.RsvpRequest;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.RsvpResult;
import com.dalai.llama.preprod.invitation.dto.PublicDtos.PublicInvitationView;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.TemplateView;
import com.dalai.llama.preprod.invitation.service.PublicInvitationService;
import com.dalai.llama.preprod.invitation.service.TemplateService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.concurrent.TimeUnit;

/** No sign-in: the template catalogue, a published invitation, and a guest's RSVP. */
@RestController
@RequestMapping("/v1/public/invites")
public class PublicInviteController {

    private final TemplateService templates;
    private final PublicInvitationService publicInvitations;
    private final com.dalai.llama.preprod.invitation.service.PaymentService payments;
    private final com.dalai.llama.preprod.invitation.service.CardVideoService cardVideos;

    /** What the card, the guest plan and AI cost; shown before anyone signs in. */
    @GetMapping("/pricing")
    public ResponseEntity<com.dalai.llama.preprod.invitation.dto.PaymentDtos.PricingView> pricing() {
        return ResponseEntity.ok(payments.pricing());
    }

    public PublicInviteController(TemplateService templates, PublicInvitationService publicInvitations,
                                  com.dalai.llama.preprod.invitation.service.PaymentService payments,
                                  com.dalai.llama.preprod.invitation.service.CardVideoService cardVideos) {
        this.payments = payments;
        this.cardVideos = cardVideos;
        this.templates = templates;
        this.publicInvitations = publicInvitations;
    }

    @GetMapping("/templates")
    public ResponseEntity<List<TemplateView>> templates(@RequestParam(defaultValue = "INVITATION") TemplateKind kind) {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(5, TimeUnit.MINUTES).cachePublic()).body(templates.catalog(kind));
    }

    @GetMapping("/w/{handle}")
    public ResponseEntity<PublicInvitationView> invitation(@PathVariable String handle, @RequestParam(name = "g", required = false) String guestToken) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Robots-Tag", "noindex")
                .body(publicInvitations.view(handle, guestToken));
    }

    /** The card playing itself, for the studio's video editor and post-production's recorder. The
     * short-lived token from the editor is the only key; drafts work too. */
    @GetMapping("/render/{token}")
    public ResponseEntity<PublicInvitationView> forRecording(@PathVariable String token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Robots-Tag", "noindex")
                .body(publicInvitations.forRecording(cardVideos.requireByToken(token)));
    }

    @PostMapping("/w/{handle}/rsvp")
    public ResponseEntity<RsvpResult> rsvp(@PathVariable String handle, @Valid @RequestBody RsvpRequest request) {
        return ResponseEntity.ok(publicInvitations.rsvp(handle, request));
    }
}
