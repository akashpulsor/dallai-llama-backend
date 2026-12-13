package com.dalai.llama.preprod.invitation.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public final class MemberDtos {
    private MemberDtos() {}

    /** Invite someone (usually a creator) to help build the card. */
    public record AddMemberRequest(@NotBlank @Email @Size(max = 254) String email, @Size(max = 120) String name) {}

    /** A creator made the card for a couple: the couple becomes the owner (they publish and pay). */
    public record HandoverRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @Size(max = 120) String name,
            @Pattern(regexp = "^$|^\\+?[0-9 ]{10,16}$", message = "must be a phone number") String phone) {}

    public record MemberView(UUID accountId, String email, String name, String role) {}
}
