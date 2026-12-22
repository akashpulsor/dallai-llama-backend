package com.dalai.llama.preprod.invitation.domain.entity;

import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.PaymentPurpose;
import com.dalai.llama.preprod.invitation.domain.PaymentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One Razorpay order and what it pays for. */
@Getter @Setter @NoArgsConstructor
@Entity @Table(name = "inv_payment")
public class InvitePayment {
    /** Assigned by PaymentService before the Razorpay order is made: the order notes and the
     * checkout carry it, so the row must keep it (a generated id made confirm answer "not found"). */
    @Id private UUID id;
    @Column(name = "account_id", nullable = false) private UUID accountId;
    @Column(name = "invitation_id") private UUID invitationId;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private PaymentPurpose purpose;
    @Enumerated(EnumType.STRING) private CardPlan plan;
    /** For CARD: the link the couple chose; published as soon as the payment lands. */
    private String handle;
    /** Bought with an invitation video: the video design chosen. */
    @Column(name = "video_template") private String videoTemplate;
    @Column(name = "amount_paise", nullable = false) private long amountPaise;
    @Column(name = "gateway_order_id", nullable = false, unique = true) private String gatewayOrderId;
    @Column(name = "gateway_payment_id") private String gatewayPaymentId;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private PaymentStatus status;
    @Column(name = "created_at", nullable = false) private OffsetDateTime createdAt;
    @Column(name = "paid_at") private OffsetDateTime paidAt;
}
