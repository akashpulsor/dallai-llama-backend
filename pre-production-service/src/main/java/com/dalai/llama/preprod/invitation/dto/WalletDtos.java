package com.dalai.llama.preprod.invitation.dto;

import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import com.dalai.llama.preprod.invitation.domain.WalletEntryStatus;
import com.dalai.llama.preprod.invitation.domain.WalletEntryType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class WalletDtos {
    private WalletDtos() {}

    public record WalletEntryView(UUID id, WalletEntryType type, WalletEntryStatus status, ChargeAction action,
                                  long amountPaise, UUID invitationId, String reference, String note, OffsetDateTime createdAt) {}

    public record WalletView(long balancePaise, String upiId, Map<ChargeAction, Long> pricesPaise, List<WalletEntryView> entries) {}

    /** The couple paid by UPI and reports the reference; ops confirm it before it counts. */
    public record RechargeRequest(@Min(10_000) @Max(1_000_000) long amountPaise, @NotBlank @Size(max = 100) String upiReference) {}
}
