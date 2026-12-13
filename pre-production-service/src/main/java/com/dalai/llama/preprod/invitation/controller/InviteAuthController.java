package com.dalai.llama.preprod.invitation.controller;

import com.dalai.llama.preprod.invitation.dto.AuthDtos.AccountView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.CodeSentView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.RequestCodeRequest;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.SessionView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.VerifyCodeRequest;
import com.dalai.llama.preprod.invitation.service.AccountService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Couples sign in with a code mailed to them. Under /v1/public because couples have no platform
 * (Keycloak) account; the X-Invite-Session token is the authorization from here on. */
@RestController
@RequestMapping("/v1/public/invites/auth")
public class InviteAuthController {

    public static final String SESSION_HEADER = "X-Invite-Session";
    private final AccountService accounts;

    public InviteAuthController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping("/code")
    public ResponseEntity<CodeSentView> requestCode(@Valid @RequestBody RequestCodeRequest request) {
        return ResponseEntity.ok(accounts.requestCode(request));
    }

    @PostMapping("/verify")
    public ResponseEntity<SessionView> verify(@Valid @RequestBody VerifyCodeRequest request) {
        return ResponseEntity.ok(accounts.verify(request));
    }

    @GetMapping("/me")
    public ResponseEntity<AccountView> me(@RequestHeader(SESSION_HEADER) String session) {
        return ResponseEntity.ok(accounts.view(accounts.requireAccount(session)));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestHeader(SESSION_HEADER) String session) {
        accounts.logout(session);
        return ResponseEntity.noContent().build();
    }
}
