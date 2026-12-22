package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.PaymentPurpose;
import com.dalai.llama.preprod.invitation.domain.PaymentStatus;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.domain.entity.InvitePayment;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.CardCheckoutRequest;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.CheckoutView;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.PaymentView;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.PricingView;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.repository.InvitePaymentRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Money in, through Razorpay: the card (LINK or GUESTS), the upgrade between them, extensions,
 * and wallet top-ups for AI. The amount is always computed here. A payment is applied exactly
 * once, whether the browser confirms it or the background check finds it (row lock + status). */
@Slf4j
@Service
public class PaymentService {

    private final InvitePaymentRepository payments;
    private final InvitationService invitationService;
    private final InvitationRepository invitations;
    private final InviteAccountRepository accounts;
    private final TemplateService templates;
    private final PublishService publishing;
    private final WalletService wallet;
    private final RazorpayGateway razorpay;
    private final InvitationProperties properties;
    private final VideoService videos;
    private final CardVideoService cardVideos;
    private final Clock clock;

    public PaymentService(InvitePaymentRepository payments, InvitationService invitationService, InvitationRepository invitations,
                          InviteAccountRepository accounts, TemplateService templates, PublishService publishing,
                          WalletService wallet, RazorpayGateway razorpay, InvitationProperties properties,
                          VideoService videos, CardVideoService cardVideos, @Qualifier("invitationClock") Clock clock) {
        this.videos = videos;
        this.cardVideos = cardVideos;
        this.payments = payments;
        this.invitationService = invitationService;
        this.invitations = invitations;
        this.accounts = accounts;
        this.templates = templates;
        this.publishing = publishing;
        this.wallet = wallet;
        this.razorpay = razorpay;
        this.properties = properties;
        this.clock = clock;
    }

    public PricingView pricing() {
        Instant now = clock.instant();
        boolean intro = properties.introOn(now);
        Map<CardPlan, Long> plans = new EnumMap<>(CardPlan.class);
        Map<CardPlan, Long> regular = new EnumMap<>(CardPlan.class);
        for (CardPlan p : CardPlan.values()) {
            if (!p.paid()) continue;
            plans.put(p, properties.priceOf(p, now));
            regular.put(p, properties.regularPriceOf(p));
        }
        Map<ChargeAction, Long> prices = new EnumMap<>(ChargeAction.class);
        for (ChargeAction a : List.of(ChargeAction.PORTRAIT_PACK, ChargeAction.VIDEO, ChargeAction.EXTEND)) prices.put(a, properties.priceOf(a));
        return new PricingView(plans, intro ? regular : null, intro ? properties.getIntroEndsAt() : null, prices, properties.getMinTopUpPaise(),
                properties.getVideoWithCardPaise(), properties.getCardVideoPaise());
    }

    // ---- checkout ------------------------------------------------------------------------------

    @Transactional
    public CheckoutView checkoutCard(UUID accountId, UUID invitationId, CardCheckoutRequest r) {
        Invitation inv = invitationService.requireOwner(accountId, invitationId);
        invitationService.requireEditable(accountId, invitationId);
        long amount;
        String description;
        switch (r.purpose()) {
            case CARD -> {
                if (inv.getPlan() != null && inv.getPlan().paid()) throw InvitationException.conflict("ALREADY_PAID", "Your card is paid for; choose your link to publish");
                if (r.plan() == null || !r.plan().paid() || r.handle() == null) throw InvitationException.badRequest("PLAN_AND_LINK", "Choose a paid plan and a link");
                publishing.requireReadyToPay(inv, r.handle());
                amount = properties.priceOf(r.plan(), clock.instant()) + templates.requireLive(inv.getTemplateCode(), TemplateKind.INVITATION).getPricePaise();
                description = r.plan() == CardPlan.GUESTS ? "Wedding card + guest tool" : "Wedding card";
                if (r.videoTemplate() != null) {
                    amount += properties.getVideoWithCardPaise() + templates.requireLive(r.videoTemplate(), TemplateKind.VIDEO).getPricePaise();
                    description += " + invitation video";
                }
            }
            case UPGRADE -> {
                if (inv.getPlan() != CardPlan.LINK) throw InvitationException.conflict("NOTHING_TO_UPGRADE", "Only a paid card on the link plan can be upgraded");
                amount = properties.priceOf(CardPlan.GUESTS, clock.instant()) - properties.priceOf(CardPlan.LINK, clock.instant());
                description = "Guest list and send tool";
            }
            case EXTEND -> {
                if (inv.getHandle() == null) throw InvitationException.conflict("NOT_PUBLISHED", "Publish the invitation first");
                amount = properties.priceOf(ChargeAction.EXTEND);
                description = "Keep the link live " + properties.getExtendDays() + " more days";
            }
            case CARD_VIDEO -> {
                if (cardVideos.paid(inv.getId())) throw InvitationException.conflict("ALREADY_PAID", "Your card video is paid for; make it from the video editor");
                amount = properties.cardVideoPriceFor(inv.getPlan());
                description = inv.getPlan() != null && inv.getPlan().paid() ? "Your card as a video" : "Your card + your card as a video";
            }
            default -> throw InvitationException.badRequest("BAD_PURPOSE", "Use the wallet checkout for top-ups");
        }
        boolean card = r.purpose() == PaymentPurpose.CARD;
        return open(accountId, inv.getId(), r.purpose(), card ? r.plan() : null, card ? r.handle() : null,
                card ? r.videoTemplate() : null, amount, description);
    }

    @Transactional
    public CheckoutView checkoutWallet(UUID accountId, long amountPaise) {
        if (amountPaise < properties.getMinTopUpPaise()) {
            throw InvitationException.badRequest("TOO_SMALL", "Add at least " + WalletService.rupees(properties.getMinTopUpPaise()));
        }
        return open(accountId, null, PaymentPurpose.WALLET, null, null, null, amountPaise, "Wallet top-up for AI portraits and videos");
    }

    private CheckoutView open(UUID accountId, UUID invitationId, PaymentPurpose purpose, CardPlan plan, String handle,
                              String videoTemplate, long amount, String description) {
        InviteAccount account = accounts.findById(accountId).orElseThrow(() -> InvitationException.notFound("Account"));
        InvitePayment p = new InvitePayment();
        p.setId(UUID.randomUUID());
        p.setAccountId(accountId);
        p.setInvitationId(invitationId);
        p.setPurpose(purpose);
        p.setPlan(plan);
        p.setHandle(handle);
        p.setVideoTemplate(videoTemplate);
        p.setAmountPaise(amount);
        p.setStatus(PaymentStatus.CREATED);
        p.setCreatedAt(OffsetDateTime.now(clock));
        p.setGatewayOrderId(razorpay.createOrder(amount, p.getId().toString(),
                Map.of("product", "invitation", "purpose", purpose.name(), "payment", p.getId().toString())));
        payments.save(p);
        log.info("invitation.payment.created payment={} purpose={} amount={}", p.getId(), purpose, amount);
        boolean placeholderEmail = account.getCreatorUserId() != null || account.isGuest();
        return new CheckoutView(p.getId(), p.getGatewayOrderId(), razorpay.keyId(), amount, description, account.getName(),
                placeholderEmail ? null : account.getEmail(), account.getPhone());
    }

    // ---- confirming ----------------------------------------------------------------------------

    /** The browser's proof from Razorpay checkout. */
    @Transactional
    public PaymentView confirm(UUID accountId, UUID paymentId, String gatewayPaymentId, String signature) {
        InvitePayment p = payments.lockById(paymentId).filter(x -> x.getAccountId().equals(accountId))
                .orElseThrow(() -> InvitationException.notFound("Payment"));
        if (p.getStatus() == PaymentStatus.CREATED) {
            if (!razorpay.validSignature(p.getGatewayOrderId(), gatewayPaymentId, signature)) {
                throw InvitationException.badRequest("BAD_SIGNATURE", "We couldn't confirm this payment. If money left your account, it will show here within a few minutes.");
            }
            markPaid(p, gatewayPaymentId);
        }
        return view(p);
    }

    /** Ask Razorpay directly: for a closed browser, a lost network, or the background check. */
    @Transactional
    public PaymentView refresh(UUID paymentId) {
        InvitePayment p = payments.lockById(paymentId).orElseThrow(() -> InvitationException.notFound("Payment"));
        if (p.getStatus() == PaymentStatus.CREATED) {
            razorpay.capturedPayment(p.getGatewayOrderId()).ifPresent(paid -> markPaid(p, paid));
        }
        return view(p);
    }

    @Transactional(readOnly = true)
    public PaymentView get(UUID accountId, UUID paymentId) {
        return payments.findById(paymentId).filter(x -> x.getAccountId().equals(accountId)).map(PaymentService::view)
                .orElseThrow(() -> InvitationException.notFound("Payment"));
    }

    @Transactional(readOnly = true)
    public InvitePayment require(UUID paymentId) {
        return payments.findById(paymentId).orElseThrow(() -> InvitationException.notFound("Payment"));
    }

    /** Recent orders nobody confirmed yet. */
    @Transactional(readOnly = true)
    public List<UUID> unconfirmed() {
        return payments.findByStatusAndCreatedAtAfterOrderByCreatedAtAsc(PaymentStatus.CREATED, OffsetDateTime.now(clock).minusDays(2))
                .stream().map(InvitePayment::getId).toList();
    }

    private void markPaid(InvitePayment p, String gatewayPaymentId) {
        p.setStatus(PaymentStatus.PAID);
        p.setGatewayPaymentId(gatewayPaymentId);
        p.setPaidAt(OffsetDateTime.now(clock));
        payments.save(p);
        switch (p.getPurpose()) {
            case CARD -> invitations.findById(p.getInvitationId()).ifPresent(inv -> {
                inv.setPlan(p.getPlan());
                invitations.save(inv);
                if (p.getVideoTemplate() != null) videos.queueWithCard(inv, p.getVideoTemplate(), properties.getVideoWithCardPaise());
            });
            case UPGRADE -> invitations.findById(p.getInvitationId()).ifPresent(inv -> {
                inv.setPlan(CardPlan.GUESTS);
                invitations.save(inv);
            });
            case EXTEND -> invitations.findById(p.getInvitationId()).ifPresent(publishing::extendPaid);
            case CARD_VIDEO -> {
                cardVideos.markPaid(p.getInvitationId(), p.getId());
                // Card + video pays for the card too: an unpaid (or free) card moves to the link plan.
                invitations.findById(p.getInvitationId()).filter(inv -> inv.getPlan() == null || !inv.getPlan().paid()).ifPresent(inv -> {
                    inv.setPlan(CardPlan.LINK);
                    invitations.save(inv);
                });
            }
            case WALLET -> accounts.findById(p.getAccountId()).ifPresent(a ->
                    wallet.credit(a, p.getAmountPaise(), "razorpay:" + gatewayPaymentId, "Paid with Razorpay"));
        }
        log.info("invitation.payment.paid payment={} purpose={} amount={}", p.getId(), p.getPurpose(), p.getAmountPaise());
    }

    static PaymentView view(InvitePayment p) {
        return new PaymentView(p.getId(), p.getPurpose(), p.getStatus(), p.getAmountPaise(), p.getInvitationId());
    }

    /** A paid card goes live with the link the couple chose at checkout, unless it was taken meanwhile. */
    public static boolean needsPublishing(InvitePayment p, Invitation inv) {
        return p.getPurpose() == PaymentPurpose.CARD && p.getStatus() == PaymentStatus.PAID
                && inv.getStatus() != InvitationStatus.PUBLISHED && p.getHandle() != null;
    }
}
