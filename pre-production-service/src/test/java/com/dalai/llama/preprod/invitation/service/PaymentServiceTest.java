package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.PaymentPurpose;
import com.dalai.llama.preprod.invitation.domain.PaymentStatus;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.domain.entity.InvitePayment;
import com.dalai.llama.preprod.invitation.domain.entity.InviteTemplate;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.CardCheckoutRequest;
import com.dalai.llama.preprod.invitation.dto.PaymentDtos.CheckoutView;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.repository.InvitePaymentRepository;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The card is paid directly (₹1,999 link, ₹2,999 with the guest tool until 31 Dec 2026; then ₹2,500 / ₹3,500); AI is paid from a wallet
 * topped up the same way. The server decides every amount and applies each payment once. */
class PaymentServiceTest {

    private final MockedService<PaymentService> mocked = MockedService.of(PaymentService.class,
            new InvitationProperties(), Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    private final PaymentService service = mocked.instance();
    private final InvitePaymentRepository payments = mocked.dependency(InvitePaymentRepository.class);
    private final RazorpayGateway razorpay = mocked.dependency(RazorpayGateway.class);
    private final UUID couple = UUID.randomUUID();
    private Invitation inv;

    @BeforeEach
    void setUp() {
        inv = new Invitation();
        inv.setId(UUID.randomUUID());
        inv.setAccountId(couple);
        inv.setStatus(InvitationStatus.DRAFT);
        inv.setTemplateCode("rajwada");
        when(mocked.dependency(InvitationService.class).requireOwner(couple, inv.getId())).thenReturn(inv);
        when(mocked.dependency(InvitationRepository.class).findById(inv.getId())).thenReturn(Optional.of(inv));
        InviteTemplate design = new InviteTemplate();
        design.setPricePaise(0);
        when(mocked.dependency(TemplateService.class).requireLive("rajwada", TemplateKind.INVITATION)).thenReturn(design);
        InviteAccount account = new InviteAccount();
        account.setId(couple);
        account.setEmail("raina@example.com");
        when(mocked.dependency(InviteAccountRepository.class).findById(couple)).thenReturn(Optional.of(account));
        when(razorpay.createOrder(anyLong(), anyString(), anyMap())).thenReturn("order_1");
    }

    private long orderedAmount() {
        ArgumentCaptor<Long> amount = ArgumentCaptor.forClass(Long.class);
        verify(razorpay).createOrder(amount.capture(), anyString(), anyMap());
        return amount.getValue();
    }

    @Test
    void theLinkPlanIs1999AndTheGuestPlanIs2999() {
        CheckoutView view = service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD, CardPlan.GUESTS, "raina-weds-arjun", null));
        assertThat(orderedAmount()).isEqualTo(299_900L);
        assertThat(view.orderId()).isEqualTo("order_1");
        verify(mocked.dependency(PublishService.class)).requireReadyToPay(inv, "raina-weds-arjun");
    }

    @Test
    void theLaunchPriceSaysWhatTheCardCostsFromWhen() {
        var pricing = service.pricing();
        assertThat(pricing.plansPaise().get(CardPlan.LINK)).isEqualTo(199_900L);
        assertThat(pricing.regularPlansPaise().get(CardPlan.LINK)).isEqualTo(250_000L);
        assertThat(pricing.priceRisesAt()).isEqualTo(Instant.parse("2026-12-31T18:30:00Z"));
    }

    @Test
    void fromThe1stOfJanuaryTheCardCosts2500() {
        MockedService<PaymentService> later = MockedService.of(PaymentService.class,
                new InvitationProperties(), Clock.fixed(Instant.parse("2026-12-31T18:30:00Z"), ZoneOffset.UTC));
        var pricing = later.instance().pricing();
        assertThat(pricing.plansPaise().get(CardPlan.LINK)).isEqualTo(250_000L);
        assertThat(pricing.plansPaise().get(CardPlan.GUESTS)).isEqualTo(350_000L);
        assertThat(pricing.regularPlansPaise()).isNull();
        assertThat(pricing.priceRisesAt()).isNull();
    }

    @Test
    void upgradingFromTheLinkPlanCostsTheDifference() {
        inv.setPlan(CardPlan.LINK);
        service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.UPGRADE, null, null, null));
        assertThat(orderedAmount()).isEqualTo(100_000L);
    }

    @Test
    void aFreeCardCanBeUpgradedToAPaidPlanButFreeIsNotForSale() {
        inv.setPlan(CardPlan.FREE);
        service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD, CardPlan.LINK, "raina-weds-arjun", null));
        assertThat(orderedAmount()).isEqualTo(199_900L);

        assertThatThrownBy(() -> service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD, CardPlan.FREE, "raina-weds-arjun", null)))
                .hasMessageContaining("paid plan");
        assertThat(service.pricing().plansPaise()).doesNotContainKey(CardPlan.FREE);
    }

    @Test
    void aPaidCardIsNotSoldTwice() {
        inv.setPlan(CardPlan.LINK);
        assertThatThrownBy(() -> service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD, CardPlan.LINK, "x-weds-y", null)))
                .hasMessageContaining("paid for");
        verify(razorpay, never()).createOrder(anyLong(), anyString(), anyMap());
    }

    @Test
    void aTopUpBelowOnePortraitPackIsRefused() {
        assertThatThrownBy(() -> service.checkoutWallet(couple, 10_000)).hasMessageContaining("at least");
    }

    private InvitePayment created(PaymentPurpose purpose, CardPlan plan, long amount) {
        InvitePayment p = new InvitePayment();
        p.setId(UUID.randomUUID());
        p.setAccountId(couple);
        p.setInvitationId(purpose == PaymentPurpose.WALLET ? null : inv.getId());
        p.setPurpose(purpose);
        p.setPlan(plan);
        p.setAmountPaise(amount);
        p.setGatewayOrderId("order_1");
        p.setStatus(PaymentStatus.CREATED);
        when(payments.lockById(p.getId())).thenReturn(Optional.of(p));
        return p;
    }

    @Test
    void aSignedCardPaymentSetsThePlanOnce() {
        InvitePayment p = created(PaymentPurpose.CARD, CardPlan.GUESTS, 299_900L);
        when(razorpay.validSignature("order_1", "pay_1", "sig")).thenReturn(true);

        service.confirm(couple, p.getId(), "pay_1", "sig");
        service.confirm(couple, p.getId(), "pay_1", "sig"); // the browser retries

        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(inv.getPlan()).isEqualTo(CardPlan.GUESTS);
        verify(razorpay, times(1)).validSignature(any(), any(), any());
    }

    @Test
    void theCardWithAVideoCosts3499AndRemembersTheVideoDesign() {
        InviteTemplate video = new InviteTemplate();
        video.setPricePaise(0);
        when(mocked.dependency(TemplateService.class).requireLive("story-of-us", TemplateKind.VIDEO)).thenReturn(video);

        service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD, CardPlan.LINK, "raina-weds-arjun", "story-of-us"));

        assertThat(orderedAmount()).isEqualTo(349_900L);
        ArgumentCaptor<InvitePayment> saved = ArgumentCaptor.forClass(InvitePayment.class);
        verify(payments).save(saved.capture());
        assertThat(saved.getValue().getVideoTemplate()).isEqualTo("story-of-us");
    }

    @Test
    void payingForTheCardWithAVideoQueuesTheVideoForOurTeam() {
        InvitePayment p = created(PaymentPurpose.CARD, CardPlan.LINK, 349_900L);
        p.setVideoTemplate("story-of-us");
        when(razorpay.validSignature("order_1", "pay_1", "sig")).thenReturn(true);

        service.confirm(couple, p.getId(), "pay_1", "sig");

        verify(mocked.dependency(VideoService.class)).queueWithCard(inv, "story-of-us", 150_000L);
    }

    @Test
    void cardPlusVideoIs2599AndAPaidCardAddsTheVideoFor600AndItIsSoldOnce() {
        service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD_VIDEO, null, null, null));
        assertThat(orderedAmount()).isEqualTo(259_900L);

        inv.setPlan(CardPlan.LINK);
        service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD_VIDEO, null, null, null));
        ArgumentCaptor<Long> amounts = ArgumentCaptor.forClass(Long.class);
        verify(razorpay, times(2)).createOrder(amounts.capture(), anyString(), anyMap());
        assertThat(amounts.getValue()).isEqualTo(60_000L);

        when(mocked.dependency(CardVideoService.class).paid(inv.getId())).thenReturn(true);
        assertThatThrownBy(() -> service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD_VIDEO, null, null, null)))
                .hasMessageContaining("paid for");
    }

    @Test
    void cardPlusVideoUnlocksTheVideoAndPaysForTheCardWithoutPublishingIt() {
        InvitePayment p = created(PaymentPurpose.CARD_VIDEO, null, 259_900L);
        when(razorpay.validSignature("order_1", "pay_1", "sig")).thenReturn(true);

        service.confirm(couple, p.getId(), "pay_1", "sig");

        verify(mocked.dependency(CardVideoService.class)).markPaid(inv.getId(), p.getId());
        assertThat(inv.getPlan()).isEqualTo(CardPlan.LINK);
        assertThat(inv.getStatus()).isNotEqualTo(com.dalai.llama.preprod.invitation.domain.InvitationStatus.PUBLISHED);
        verify(mocked.dependency(VideoService.class), never()).queueWithCard(any(), any(), anyLong());
    }

    @Test
    void theVideoAddedToAGuestPlanCardKeepsThatPlan() {
        inv.setPlan(CardPlan.GUESTS);
        InvitePayment p = created(PaymentPurpose.CARD_VIDEO, null, 60_000L);
        when(razorpay.validSignature("order_1", "pay_1", "sig")).thenReturn(true);

        service.confirm(couple, p.getId(), "pay_1", "sig");

        assertThat(inv.getPlan()).isEqualTo(CardPlan.GUESTS);
    }

    @Test
    void theCardAloneQueuesNoVideo() {
        InvitePayment p = created(PaymentPurpose.CARD, CardPlan.LINK, 199_900L);
        when(razorpay.validSignature("order_1", "pay_1", "sig")).thenReturn(true);

        service.confirm(couple, p.getId(), "pay_1", "sig");

        verify(mocked.dependency(VideoService.class), never()).queueWithCard(any(), any(), anyLong());
    }

    @Test
    void aForgedSignatureChangesNothing() {
        InvitePayment p = created(PaymentPurpose.CARD, CardPlan.LINK, 199_900L);
        when(razorpay.validSignature("order_1", "pay_1", "forged")).thenReturn(false);

        assertThatThrownBy(() -> service.confirm(couple, p.getId(), "pay_1", "forged")).hasMessageContaining("couldn't confirm");
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.CREATED);
        assertThat(inv.getPlan()).isNull();
    }

    @Test
    void aTopUpFoundByTheBackgroundCheckCreditsTheWallet() {
        InvitePayment p = created(PaymentPurpose.WALLET, null, 59_900L);
        when(razorpay.capturedPayment("order_1")).thenReturn(Optional.of("pay_9"));

        service.refresh(p.getId());

        verify(mocked.dependency(WalletService.class)).credit(any(InviteAccount.class), eq(59_900L), eq("razorpay:pay_9"), anyString());
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PAID);
    }
}
