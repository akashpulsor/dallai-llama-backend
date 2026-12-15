package com.dalai.llama.preprod.invitation.web;

import com.dalai.llama.preprod.invitation.controller.StudioController;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.service.AccountService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.HandlerMapping;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The studio account behind a call comes from the way its path signs callers in, never from
 * anything else the client sends. */
class StudioCallerResolverTest {

    private final AccountService accounts = mock(AccountService.class);
    private final StudioCallerResolver resolver = new StudioCallerResolver(accounts);
    private final UUID userId = UUID.randomUUID();

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void theStudioAnswersOnTheSiteAndOnBothCreatorAppPaths() {
        assertThat(StudioController.class.getAnnotation(RequestMapping.class).value()).containsExactlyInAnyOrder(
                "/v1/public/invites/studio", "/v1/invites/studio", "/v1/invites/couple-studio");
    }

    @Test
    void theCreatorAppAsACreatorGetsTheirOwnStudioAccountFromTheVerifiedToken() throws Exception {
        signedIn("Asha Rao");
        InviteAccount account = account();
        when(accounts.creatorAccount(userId, "Asha Rao")).thenReturn(account);
        MockHttpServletRequest request = call("/v1/invites/studio/invitations/{id}");
        request.addHeader("X-Invite-Session", "someone-elses-session");

        assertThat(resolve(request)).isEqualTo(account.getId());
        verify(accounts, never()).requireAccount(anyString());
    }

    @Test
    void theCreatorAppAsACoupleGetsTheAccountTheirSignInIsLinkedTo() throws Exception {
        signedIn(null);
        InviteAccount account = account();
        when(accounts.requireLinkedCouple(userId)).thenReturn(account);
        assertThat(resolve(call("/v1/invites/couple-studio/invitations"))).isEqualTo(account.getId());
    }

    @Test
    void theSiteUsesItsStudioSession() throws Exception {
        InviteAccount account = account();
        when(accounts.requireAccount("session-token")).thenReturn(account);
        MockHttpServletRequest request = call("/v1/public/invites/studio/invitations");
        request.addHeader("X-Invite-Session", "session-token");
        assertThat(resolve(request)).isEqualTo(account.getId());
    }

    @Test
    void anAppPathWithoutAVerifiedTokenIsRefused() {
        assertThatThrownBy(() -> resolve(call("/v1/invites/studio/invitations")))
                .isInstanceOfSatisfying(InvitationException.class, e -> assertThat(e.getCode()).isEqualTo("UNAUTHORIZED"));
    }

    // ---- helpers ----

    private void signedIn(String name) {
        Jwt.Builder jwt = Jwt.withTokenValue("t").header("alg", "none").subject(userId.toString())
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60));
        if (name != null) jwt.claim("name", name);
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt.build()));
    }

    private static MockHttpServletRequest call(String pattern) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", pattern);
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, pattern);
        return request;
    }

    private static InviteAccount account() {
        InviteAccount account = new InviteAccount();
        account.setId(UUID.randomUUID());
        return account;
    }

    private UUID resolve(MockHttpServletRequest request) throws Exception {
        Method list = StudioController.class.getMethod("list", UUID.class);
        MethodParameter caller = new MethodParameter(list, 0);
        assertThat(resolver.supportsParameter(caller)).isTrue();
        return resolver.resolveArgument(caller, null, new ServletWebRequest(request), null);
    }
}
