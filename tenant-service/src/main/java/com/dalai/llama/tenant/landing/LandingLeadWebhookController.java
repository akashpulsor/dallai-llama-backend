package com.dalai.llama.tenant.landing;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;

/** The landing Worker posts each saved lead here to have it mailed. Public (the Worker runs at
 * the edge, outside the mesh), so it sits on the {@code /api/v1/webhooks/*} prefix and is guarded
 * by a shared secret and a timestamp window, like the inbound-email webhook. */
@Slf4j
@Hidden
@RestController
@RequiredArgsConstructor
public class LandingLeadWebhookController {

    public static final String PATH = "/api/v1/webhooks/landing-leads";

    private final LandingLeadProperties properties;
    private final LandingLeadNotifier notifier;
    private final Clock clock;

    public record Receipt(String status) {
    }

    @PostMapping(value = PATH, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Receipt> receive(@RequestHeader(value = "X-Webhook-Secret", required = false) String secret,
                                           @RequestHeader(value = "X-Webhook-Timestamp", required = false) String timestamp,
                                           @Valid @RequestBody LandingLead lead) {
        String configured = properties.webhookSecret();
        if (configured == null || configured.isBlank()) {
            log.error("Landing lead webhook called but landing-leads.webhook-secret is not set; refusing");
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new Receipt("not configured"));
        }
        if (secret == null || !MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8), configured.getBytes(StandardCharsets.UTF_8))
                || !withinWindow(timestamp)) {
            log.warn("Landing lead webhook rejected: bad secret or timestamp");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new Receipt("unauthorized"));
        }
        notifier.notify(lead);
        log.info("Landing lead {} received", lead.id());
        return ResponseEntity.accepted().body(new Receipt("accepted"));
    }

    private boolean withinWindow(String timestamp) {
        try {
            long sent = Long.parseLong(timestamp == null ? "" : timestamp.trim());
            return Math.abs(clock.instant().getEpochSecond() - sent) <= properties.timestampToleranceSeconds();
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
