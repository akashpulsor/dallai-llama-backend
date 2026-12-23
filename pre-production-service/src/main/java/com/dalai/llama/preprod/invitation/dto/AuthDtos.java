package com.dalai.llama.preprod.invitation.dto;

import com.dalai.llama.preprod.invitation.domain.AccountRelation;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Sign-in by a code mailed to the couple: no Google, no SMS provider needed. */
public final class AuthDtos {
    private AuthDtos() {}

    public record RequestCodeRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Pattern(regexp = "^\\+?[0-9 ]{10,16}$", message = "must be a phone number") String phone,
            @Size(max = 120) String name,
            AccountRelation relation) {}

    public record VerifyCodeRequest(
            @NotBlank @Email String email,
            @NotBlank @Pattern(regexp = "^[0-9]{6}$", message = "must be the 6-digit code") String code) {}

    /** A guest who has paid keeps their cards: a new account with this email and password. */
    public record RegisterRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 72, message = "must be 8 to 72 characters") String password,
            @NotBlank @Pattern(regexp = "^\\+?[0-9 ]{10,16}$", message = "must be a phone number") String phone,
            @Size(max = 120) String name,
            AccountRelation relation) {}

    public record LoginRequest(@NotBlank @Email String email, @NotBlank @Size(max = 72) String password) {}

    public record CodeSentView(String email, int validMinutes) {}

    /** emailCode: only when joining invitations already waiting under the account's email. */
    public record KeycloakSignInRequest(@Size(max = 6) String emailCode) {}

    /** relation: who they are to the couple (asked before a free card goes live, if sign-up didn't). */
    public record ProfileRequest(@Size(max = 120) String name,
                                 @Pattern(regexp = "^$|^\\+?[0-9 ]{10,16}$", message = "must be a phone number") String phone,
                                 AccountRelation relation) {}

    /** creatorUserId is set when the account is a creator signed in from the creator app. */
    /** {@code guest}: trying the studio before signing in; {@code email} is then a placeholder. */
    public record AccountView(UUID id, String email, String phone, String name, long walletBalancePaise, UUID creatorUserId,
                              boolean guest, AccountRelation relation) {}

    /** {@code token} goes in the X-Invite-Session header of every later call. */
    public record SessionView(String token, OffsetDateTime expiresAt, AccountView account) {}
}
