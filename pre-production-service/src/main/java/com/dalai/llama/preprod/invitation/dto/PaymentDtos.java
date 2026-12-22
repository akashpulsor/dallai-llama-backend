package com.dalai.llama.preprod.invitation.dto;

import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import com.dalai.llama.preprod.invitation.domain.PaymentPurpose;
import com.dalai.llama.preprod.invitation.domain.PaymentStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public final class PaymentDtos {
    private PaymentDtos() {}

    /** CARD needs plan + handle; UPGRADE and EXTEND need neither. */
    /** videoTemplate: a video design code to buy the card with an invitation video, or null for the card alone. */
    public record CardCheckoutRequest(@NotNull PaymentPurpose purpose, CardPlan plan, @Size(max = 48) String handle,
                                      @Size(max = 64) String videoTemplate) {}

    public record WalletCheckoutRequest(@Max(1_000_000) long amountPaise) {}

    /** What Razorpay checkout needs in the browser. The amount is decided here, never by the browser. */
    public record CheckoutView(UUID paymentId, String orderId, String keyId, long amountPaise, String description,
                               String name, String email, String phone) {}

    /** What Razorpay checkout hands back on success. */
    public record ConfirmRequest(@NotBlank @Size(max = 64) String gatewayPaymentId, @NotBlank @Size(max = 200) String signature) {}

    public record PaymentView(UUID id, PaymentPurpose purpose, PaymentStatus status, long amountPaise, UUID invitationId) {}

    /** After paying for the card: the invitation, and why it isn't live yet if the link was taken meanwhile. */
    public record PaymentResultView(PaymentView payment, InvitationDtos.InvitationView invitation, String publishProblem) {}

    /** plansPaise is what the card costs now. While the launch price runs, regularPlansPaise is what it costs from
     * priceRisesAt; both are null once it has risen. */
    public record PricingView(Map<CardPlan, Long> plansPaise, Map<CardPlan, Long> regularPlansPaise, Instant priceRisesAt,
                              Map<ChargeAction, Long> pricesPaise, long minTopUpPaise,
                              long videoWithCardPaise, long cardVideoPaise) {}
}
