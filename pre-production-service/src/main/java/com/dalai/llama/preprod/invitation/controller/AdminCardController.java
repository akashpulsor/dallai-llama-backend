package com.dalai.llama.preprod.invitation.controller;

import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.MediaKind;
import com.dalai.llama.preprod.invitation.dto.AdminCardDtos.CardDetail;
import com.dalai.llama.preprod.invitation.dto.AdminCardDtos.CardRow;
import com.dalai.llama.preprod.invitation.dto.AdminCardDtos.UploadView;
import com.dalai.llama.preprod.invitation.service.AdminCardService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** The ops page's Cards and Uploads tabs: every invitation card (live or draft) and every photo
 * and song people uploaded. Ops perimeter: /api/v1/internal/admin/** is reached only through
 * ops.dalaillama.in's oauth2-proxy-gated VirtualService. Read-only. */
@RestController
@RequestMapping("/api/v1/internal/admin/invites")
public class AdminCardController {

    private final AdminCardService cards;

    public AdminCardController(AdminCardService cards) {
        this.cards = cards;
    }

    @GetMapping("/cards")
    public ResponseEntity<List<CardRow>> cards(@RequestParam(required = false) InvitationStatus status,
                                               @RequestParam(defaultValue = "100") int limit) {
        return ResponseEntity.ok(cards.cards(status, limit));
    }

    @GetMapping("/cards/{id}")
    public ResponseEntity<CardDetail> card(@PathVariable UUID id) {
        return ResponseEntity.ok(cards.card(id));
    }

    @GetMapping("/uploads")
    public ResponseEntity<List<UploadView>> uploads(@RequestParam(required = false) MediaKind kind,
                                                    @RequestParam(defaultValue = "100") int limit) {
        return ResponseEntity.ok(cards.uploads(kind, limit));
    }
}
