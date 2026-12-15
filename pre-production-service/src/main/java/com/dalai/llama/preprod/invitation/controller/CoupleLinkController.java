package com.dalai.llama.preprod.invitation.controller;

import com.dalai.llama.preprod.invitation.dto.AuthDtos.AccountView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.CodeSentView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.KeycloakSignInRequest;
import com.dalai.llama.preprod.invitation.service.AccountService;
import com.dalai.llama.preprod.invitation.service.CoupleIdentity;
import com.dalai.llama.preprod.invitation.web.StudioCallerResolver;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A couple in the creator app (wedding mode) links their Keycloak sign-in to their studio account
 * once; after that the studio's {@code /v1/invites/couple-studio/**} endpoints take the same token.
 * Invitations already waiting under their email join only with proof the email is theirs (see
 * {@link AccountService#linkCoupleAccount}). */
@RestController
@RequestMapping(StudioCallerResolver.COUPLE_BASE + "/link")
public class CoupleLinkController {

    private final AccountService accounts;
    private final CoupleIdentity couples;

    public CoupleLinkController(AccountService accounts, CoupleIdentity couples) {
        this.accounts = accounts;
        this.couples = couples;
    }

    /** Idempotent: an account already linked comes straight back. 409 NEEDS_EMAIL_CODE when
     * invitations wait under an unverified email; send {@code emailCode} from {@link #mailCode}. */
    @PostMapping
    public ResponseEntity<AccountView> link(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
                                            @Valid @RequestBody(required = false) KeycloakSignInRequest r) {
        return ResponseEntity.ok(accounts.linkCoupleAccount(couples.require(authorization), r == null ? null : r.emailCode()));
    }

    /** Mails a code to the email on the couple's Keycloak account, to prove it before linking. */
    @PostMapping("/code")
    public ResponseEntity<CodeSentView> mailCode(@RequestHeader(HttpHeaders.AUTHORIZATION) String authorization) {
        return ResponseEntity.ok(accounts.mailCode(couples.require(authorization).email()));
    }
}
