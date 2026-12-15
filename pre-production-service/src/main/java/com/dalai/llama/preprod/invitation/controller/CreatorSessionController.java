package com.dalai.llama.preprod.invitation.controller;

import com.dalai.llama.preprod.invitation.dto.AuthDtos.SessionView;
import com.dalai.llama.preprod.invitation.dto.CreatorRequestDtos.CreatorSessionRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.service.AccountService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** The creator app (tenant login, through the gateway) opens the invitation studio as the creator:
 * this returns a studio session for the creator's own studio account, so the studio's editor and
 * every rule in it work for creators unchanged.
 *
 * @deprecated The creator app now calls the studio itself at {@code /v1/invites/studio/**} with
 * its Keycloak token (see StudioCallerResolver). Kept only so creator-app tabs opened before that
 * release keep working; nothing else calls it. Delete it in the release after the creator app's. */
@Deprecated(forRemoval = true)
@RestController
@RequestMapping("/v1/invites/creator")
public class CreatorSessionController {

    private final AccountService accounts;

    public CreatorSessionController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping("/session")
    public ResponseEntity<SessionView> session(@AuthenticationPrincipal Jwt jwt,
                                               @Valid @RequestBody(required = false) CreatorSessionRequest r) {
        // The verified JWT subject (this path requires a valid creator login), never a client header.
        UUID userId = subjectOf(jwt);
        return ResponseEntity.ok(accounts.creatorSession(userId, r == null ? null : r.name()));
    }

    private static UUID subjectOf(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (RuntimeException ex) { // no token, or a subject that is not a user id
            throw InvitationException.unauthorized("Sign in to the creator app first");
        }
    }
}
