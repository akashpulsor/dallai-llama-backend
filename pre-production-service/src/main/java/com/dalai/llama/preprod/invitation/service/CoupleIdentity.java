package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.exception.InvitationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

/** Couples sign in or create their account with Keycloak, in the same realm as creators. This
 * checks the access token and says who it is: the subject is trusted; the email is trusted only
 * when Keycloak marks it verified (the realm doesn't make people confirm their address). */
@Slf4j
@Component
public class CoupleIdentity {

    public record Couple(UUID userId, String email, boolean emailVerified, String name) {}

    private final Supplier<JwtDecoder> decoder;

    /** The creators' token decoder (spring.security.oauth2.resourceserver), the same realm. */
    @Autowired
    public CoupleIdentity(ObjectProvider<JwtDecoder> decoder) {
        this((Supplier<JwtDecoder>) decoder::getObject);
    }

    CoupleIdentity(Supplier<JwtDecoder> decoder) {
        this.decoder = decoder;
    }

    public Couple require(String authorization) {
        String bearer = authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)
                ? authorization.substring(7).trim() : null;
        if (bearer == null || bearer.isEmpty()) throw InvitationException.unauthorized("Sign in first");
        Jwt jwt;
        try {
            jwt = decoder.get().decode(bearer);
        } catch (JwtException ex) {
            throw InvitationException.unauthorized("Your sign-in has expired. Sign in again.");
        }
        String email = jwt.getClaimAsString("email");
        UUID userId;
        try {
            userId = UUID.fromString(jwt.getSubject());
        } catch (RuntimeException ex) {
            throw InvitationException.unauthorized("Sign in again");
        }
        if (email == null || email.isBlank()) {
            throw InvitationException.badRequest("NO_EMAIL", "Your account has no email address; add one and sign in again");
        }
        String name = jwt.getClaimAsString("name");
        return new Couple(userId, email.trim().toLowerCase(Locale.ROOT), Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")),
                name == null || name.isBlank() ? null : name.trim());
    }
}
