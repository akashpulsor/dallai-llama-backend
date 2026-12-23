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

/** Money in, through Razorpay: the card on a paid plan (GUESTS, VIDEO, VIDEO_MUSIC), a step up to a
 * higher plan (from FREE too), extensions, and wallet top-ups for AI. The amount is always computed here. A payment is applied exactly
 * once, whether the browser confirms it or the background check finds it (row lock + status). */
@Slf4j
@Service
public class PaymentService {

    /** Free testing (InvitationProperties.freeTesting): orders and the key the browser sees. */
    static final String FREE_TEST = "free_test_";
    public static final String FREE_TEST_KEY = "free_test";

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
            if (!p.onSale()) continue;
            plans.put(p, properties.priceOf(p, now));
            regular.put(p, properties.regularPriceOf(p));
        }
        Map<ChargeAction, Long> prices = new EnumMap<>(ChargeAction.class);
        for (ChargeAction a : List.of(ChargeAction.PORTRAIT_PACK, ChargeAction.VIDEO, ChargeAction.EXTEND)) prices.put(a, properties.priceOf(a));
        return new PricingView(plans, intro ? regular : null, intro ? properties.getIntroEndsAt() : null, prices, properties.getMinTopUpPaise(),
                properties.getVideoWithCardPaise(), properties.priceOf(CardPlan.VIDEO, now));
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
                if (inv.getPlan() != null) throw InvitationException.conflict("ALREADY_ON_A_PLAN", "Your card already has a plan; move it up from the Publish tab");
                if (r.plan() == null || !r.plan().onSale() || r.handle() == null) throw InvitationException.badRequest("PLAN_AND_LINK", "Choose a plan and a link");
                if (r.videoTemplate() != null) throw InvitationException.badRequest("NO_TEAM_VIDEO", "Choose a video plan: your card becomes the video");
                publishing.requireReadyToPay(inv, r.handle());
                amount = properties.priceOf(r.plan(), clock.instant()) + templates.requireLive(inv.getTemplateCode(), TemplateKind.INVITATION).getPricePaise();
                description = describe(r.plan());
            }
            case UPGRADE -> {
                // A free or paid card moves up a plan; the target defaults to card + guests (the earlier, target-less upgrade).
                CardPlan to = r.plan() == null ? CardPlan.GUESTS : r.plan();
                if (inv.getPlan() == null) throw InvitationException.conflict("NOTHING_TO_UPGRADE", "Choose a plan for your card first");
                if (!to.onSale() || to.ordinal() <= inv.getPlan().ordinal()) {
                    throw InvitationException.conflict("NOTHING_TO_UPGRADE", "Your card's plan already includes this");
                }
                amount = properties.upgradePrice(inv.getPlan(), to, clock.instant());
                if (amount <= 0) throw InvitationException.conflict("NOTHING_TO_UPGRADE", "Your card's plan already includes this");
                description = describe(to);
            }
            case EXTEND -> {
                if (inv.getHandle() == null) throw InvitationException.conflict("NOT_PUBLISHED", "Publish the invitation first");
                amount = properties.priceOf(ChargeAction.EXTEND);
                description = "Keep the link live " + properties.getExtendDays() + " more days";
            }
            case CARD_VIDEO -> throw InvitationException.badRequest("CHOOSE_A_PLAN", "The video comes with the video plans: choose one in the Publish tab");
            default -> throw InvitationException.badRequest("BAD_PURPOSE", "Use the wallet checkout for top-ups");
        }
        boolean card = r.purpose() == PaymentPurpose.CARD;
        CardPlan plan = switch (r.purpose()) {
            case CARD -> r.plan();
            case UPGRADE -> r.plan() == null ? CardPlan.GUESTS : r.plan();
            default -> null;
        };
        return open(accountId, inv.getId(), r.purpose(), plan, card ? r.handle() : null, null, amount, description);
    }

    private static String describe(CardPlan plan) {
        return switch (plan) {
            case VIDEO -> "Wedding card + guest management + card video";
            case VIDEO_MUSIC -> "Wedding card + guest management + card video + AI song";
            default -> "Wedding card + guest management";
        };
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
        if (properties.isFreeTesting()) {
            if (purpose == PaymentPurpose.WALLET) {
                throw InvitationException.badRequest("FREE_TESTING", "Wallet top-ups are off while the studio is in free testing");
            }
            p.setGatewayOrderId(FREE_TEST + p.getId());
        } else {
            p.setGatewayOrderId(razorpay.createOrder(amount, p.getId().toString(),
                    Map.of("product", "invitation", "purpose", purpose.name(), "payment", p.getId().toString())));
        }
        payments.save(p);
        log.info("invitation.payment.created payment={} purpose={} amount={}", p.getId(), purpose, amount);
        boolean placeholderEmail = account.getCreatorUserId() != null || account.isGuest();
        return new CheckoutView(p.getId(), p.getGatewayOrderId(), properties.isFreeTesting() ? FREE_TEST_KEY : razorpay.keyId(), amount, description, account.getName(),
                placeholderEmail ? null : account.getEmail(), account.getPhone());
    }

    // ---- confirming ----------------------------------------------------------------------------

    /** The browser's proof from Razorpay checkout. */
    @Transactional
    public PaymentView confirm(UUID accountId, UUID paymentId, String gatewayPaymentId, String signature) {
        InvitePayment p = payments.lockById(paymentId).filter(x -> x.getAccountId().equals(accountId))
                .orElseThrow(() -> InvitationException.notFound("Payment"));
        if (p.getStatus() == PaymentStatus.CREATED && properties.isFreeTesting() && p.getGatewayOrderId().startsWith(FREE_TEST)) {
            markPaid(p, FREE_TEST + "paid"); // free testing: no money moves
        }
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
        if (p.getStatus() == PaymentStatus.CREATED && !p.getGatewayOrderId().startsWith(FREE_TEST)) {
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
                // Only ever up: a stale upgrade paid after a bigger one never takes the card down.
                CardPlan to = p.getPlan() == null ? CardPlan.GUESTS : p.getPlan();
                if (inv.getPlan() == null || to.ordinal() > inv.getPlan().ordinal()) inv.setPlan(to);
                invitations.save(inv);
            });
            case EXTEND -> invitations.findById(p.getInvitationId()).ifPresent(publishing::extendPaid);
            case CARD_VIDEO -> {
                // No longer sold (the video comes with the video plans); kept for a payment opened before.
                cardVideos.markPaid(p.getInvitationId(), p.getId());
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
