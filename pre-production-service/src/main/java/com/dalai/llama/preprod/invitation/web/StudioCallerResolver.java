package com.dalai.llama.preprod.invitation.web;

import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.service.AccountService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.HandlerMapping;

import java.util.UUID;

import static com.dalai.llama.preprod.invitation.controller.InviteAuthController.SESSION_HEADER;

/** Who is calling the studio, by the path the endpoint was reached on:
 * <ul>
 *   <li>{@link #CREATOR_BASE}: the creator app as a creator. The gateway and the JWT filter chain
 *       have verified the Keycloak token; the creator's studio account is made on first use.</li>
 *   <li>{@link #COUPLE_BASE}: the creator app as a couple (wedding mode), same token, for the studio
 *       account their sign-in was linked to (409 NOT_LINKED until it is).</li>
 *   <li>{@link #PUBLIC_BASE}: dalaillama.in, with the X-Invite-Session header.</li>
 * </ul>
 * The account always comes from a verified token or session, never from anything else the client sends. */
@Component
public class StudioCallerResolver implements HandlerMethodArgumentResolver {

    public static final String PUBLIC_BASE = "/v1/public/invites/studio";
    public static final String CREATOR_BASE = "/v1/invites/studio";
    public static final String COUPLE_BASE = "/v1/invites/couple-studio";

    private final AccountService accounts;

    public StudioCallerResolver(AccountService accounts) {
        this.accounts = accounts;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(StudioCaller.class) && UUID.class.equals(parameter.getParameterType());
    }

    @Override
    public UUID resolveArgument(MethodParameter parameter, ModelAndViewContainer mav, NativeWebRequest web, WebDataBinderFactory binders) {
        HttpServletRequest request = web.getNativeRequest(HttpServletRequest.class);
        String pattern = request == null ? null : (String) request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (pattern == null) throw InvitationException.unauthorized("Sign in first");
        if (pattern.startsWith(CREATOR_BASE + "/")) {
            Jwt jwt = verifiedJwt();
            return accounts.creatorAccount(subjectOf(jwt), jwt.getClaimAsString("name")).getId();
        }
        if (pattern.startsWith(COUPLE_BASE + "/")) {
            return accounts.requireLinkedCouple(subjectOf(verifiedJwt())).getId();
        }
        return accounts.requireAccount(request.getHeader(SESSION_HEADER)).getId();
    }

    /** Set by the JWT filter chain, which every non-public /v1/invites path goes through. */
    private static Jwt verifiedJwt() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof Jwt jwt) return jwt;
        throw InvitationException.unauthorized("Sign in first");
    }

    private static UUID subjectOf(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (RuntimeException ex) { // a subject that is not a user id
            throw InvitationException.unauthorized("Sign in again");
        }
    }
}
