package com.dalai.llama.preprod.invitation.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Ops-only requests (mesh-internal /api/v1/internal/invites/admin/**). */
public final class AdminDtos {
    private AdminDtos() {}

    public record DecideRechargeRequest(boolean approve, @Size(max = 300) String note) {}

    public record CreditRequest(@NotBlank @Email String email, @Min(100) @Max(10_000_000) long amountPaise,
                                @NotBlank @Size(max = 100) String reference, @Size(max = 300) String note) {}

    public record TakedownRequest(@NotBlank @Size(max = 300) String reason) {}
}
