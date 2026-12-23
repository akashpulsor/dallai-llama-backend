package com.dalai.llama.preprod.invitation.controller;

import com.dalai.llama.preprod.invitation.dto.AuthDtos.AccountView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.CodeSentView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.LoginRequest;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.RegisterRequest;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.RequestCodeRequest;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.SessionView;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.VerifyCodeRequest;
import com.dalai.llama.preprod.invitation.service.AccountService;
import com.dalai.llama.preprod.invitation.service.GuestLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import com.dalai.llama.preprod.invitation.service.CoupleIdentity;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.ProfileRequest;
import com.dalai.llama.preprod.invitation.dto.AuthDtos.KeycloakSignInRequest;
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

    private final CoupleIdentity couples;
    private final GuestLimiter guestLimiter;

    public InviteAuthController(AccountService accounts, CoupleIdentity couples, GuestLimiter guestLimiter) {
        this.accounts = accounts;
        this.couples = couples;
        this.guestLimiter = guestLimiter;
    }

    /** Try the studio without signing in: design, preview, pay and publish, then sign in to keep
     * it. A few per address an hour. */
    @PostMapping("/guest")
    public ResponseEntity<SessionView> guest(HttpServletRequest request) {
        guestLimiter.admit(clientAddress(request));
        return ResponseEntity.ok(accounts.guestSession());
    }

    /** After paying: the guest saves their cards to a new account with email and password. */
    @PostMapping("/register")
    public ResponseEntity<SessionView> register(@RequestHeader(value = SESSION_HEADER, required = false) String guestSession,
                                                @Valid @RequestBody RegisterRequest r) {
        return ResponseEntity.ok(accounts.register(guestSession, r));
    }

    @PostMapping("/login")
    public ResponseEntity<SessionView> login(@RequestHeader(value = SESSION_HEADER, required = false) String guestSession,
                                             @Valid @RequestBody LoginRequest r) {
        return ResponseEntity.ok(accounts.login(r, guestSession));
    }

    /** Behind Cloudflare and the gateway: the visitor's address is the first one forwarded. */
    static String clientAddress(HttpServletRequest request) {
        String cf = request.getHeader("CF-Connecting-IP");
        if (cf != null && !cf.isBlank()) return cf.trim();
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) return forwarded.split(",")[0].trim();
        return request.getRemoteAddr();
    }

    /** Keycloak sign-in (couples realm): the access token in, a studio session out. */
    @PostMapping("/keycloak")
    public ResponseEntity<SessionView> keycloak(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                @RequestBody(required = false) KeycloakSignInRequest r) {
        return ResponseEntity.ok(accounts.coupleSession(couples.require(authorization), r == null ? null : r.emailCode()));
    }

    /** Mails a code to the signed-in couple's email, to join invitations already waiting for it. */
    @PostMapping("/keycloak/code")
    public ResponseEntity<CodeSentView> keycloakCode(@RequestHeader(value = "Authorization", required = false) String authorization) {
        return ResponseEntity.ok(accounts.mailCode(couples.require(authorization).email()));
    }

    @PutMapping("/me")
    public ResponseEntity<AccountView> updateMe(@RequestHeader(SESSION_HEADER) String session, @Valid @RequestBody ProfileRequest r) {
        return ResponseEntity.ok(accounts.updateProfile(accounts.requireAccount(session).getId(), r.name(), r.phone(), r.relation()));
    }

    @PostMapping("/code")
    public ResponseEntity<CodeSentView> requestCode(@Valid @RequestBody RequestCodeRequest request) {
        return ResponseEntity.ok(accounts.requestCode(request));
    }

    @PostMapping("/verify")
    public ResponseEntity<SessionView> verify(@RequestHeader(value = SESSION_HEADER, required = false) String guestSession,
                                              @Valid @RequestBody VerifyCodeRequest request) {
        return ResponseEntity.ok(accounts.verify(request, guestSession));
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
