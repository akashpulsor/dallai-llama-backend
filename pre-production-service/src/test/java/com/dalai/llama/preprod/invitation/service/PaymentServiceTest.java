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

/** The card is free (FREE), or paid directly on a plan: card + guests ₹1,499, card video ₹1,999, card video with an AI song
 * ₹2,499 until 14 Jan 2027, then ₹500 more each; a card moves up a plan for the difference. The server decides every amount and applies each payment once. */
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
    void cardPlusGuestsIs1499TheVideoPlan1999AndTheVideoWithAnAiSong2499() {
        CheckoutView view = service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD, CardPlan.GUESTS, "raina-weds-arjun", null));
        assertThat(orderedAmount()).isEqualTo(149_900L);
        assertThat(view.orderId()).isEqualTo("order_1");
        assertThat(view.description()).isEqualTo("Wedding card + guest management");
        verify(mocked.dependency(PublishService.class)).requireReadyToPay(inv, "raina-weds-arjun");

        var plans = service.pricing().plansPaise();
        assertThat(plans).containsEntry(CardPlan.GUESTS, 149_900L).containsEntry(CardPlan.VIDEO, 199_900L).containsEntry(CardPlan.VIDEO_MUSIC, 249_900L);
    }

    @Test
    void theLaunchPriceRunsTill14JanuaryAndOnlyThePlansOnSaleAreListed() {
        var pricing = service.pricing();
        assertThat(pricing.regularPlansPaise()).containsEntry(CardPlan.GUESTS, 199_900L).containsEntry(CardPlan.VIDEO, 249_900L)
                .containsEntry(CardPlan.VIDEO_MUSIC, 299_900L);
        assertThat(pricing.priceRisesAt()).isEqualTo(Instant.parse("2027-01-14T18:30:00Z"));
        assertThat(pricing.plansPaise()).doesNotContainKeys(CardPlan.FREE, CardPlan.LINK);
        assertThat(pricing.cardVideoPaise()).isEqualTo(199_900L);
    }

    @Test
    void fromThe15thOfJanuaryEachPlanCosts500More() {
        MockedService<PaymentService> later = MockedService.of(PaymentService.class,
                new InvitationProperties(), Clock.fixed(Instant.parse("2027-01-14T18:30:00Z"), ZoneOffset.UTC));
        var pricing = later.instance().pricing();
        assertThat(pricing.plansPaise()).containsEntry(CardPlan.GUESTS, 199_900L).containsEntry(CardPlan.VIDEO, 249_900L)
                .containsEntry(CardPlan.VIDEO_MUSIC, 299_900L);
        assertThat(pricing.regularPlansPaise()).isNull();
        assertThat(pricing.priceRisesAt()).isNull();
    }

    @Test
    void aFreeCardMovesUpToAnyPaidPlanForThatPlansPrice() {
        inv.setPlan(CardPlan.FREE);
        service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.UPGRADE, CardPlan.VIDEO_MUSIC, null, null));
        assertThat(orderedAmount()).isEqualTo(249_900L);
    }

    @Test
    void aPaidCardMovesUpForTheDifference() {
        inv.setPlan(CardPlan.GUESTS);
        service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.UPGRADE, CardPlan.VIDEO, null, null));
        assertThat(orderedAmount()).isEqualTo(50_000L);
        ArgumentCaptor<InvitePayment> saved = ArgumentCaptor.forClass(InvitePayment.class);
        verify(payments).save(saved.capture());
        assertThat(saved.getValue().getPlan()).isEqualTo(CardPlan.VIDEO);
    }

    @Test
    void inFreeTestingACardCheckoutIsPaidAtOnceWithNoRazorpay() {
        InvitationProperties testing = new InvitationProperties();
        testing.setFreeTesting(true);
        MockedService<PaymentService> free = MockedService.of(PaymentService.class, testing,
                Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
        when(free.dependency(InvitationService.class).requireOwner(couple, inv.getId())).thenReturn(inv);
        when(free.dependency(InvitationRepository.class).findById(inv.getId())).thenReturn(Optional.of(inv));
        InviteTemplate design = new InviteTemplate();
        when(free.dependency(TemplateService.class).requireLive("rajwada", TemplateKind.INVITATION)).thenReturn(design);
        InviteAccount account = new InviteAccount();
        account.setId(couple);
        account.setEmail("raina@example.com");
        when(free.dependency(InviteAccountRepository.class).findById(couple)).thenReturn(Optional.of(account));

        CheckoutView view = free.instance().checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD, CardPlan.VIDEO_MUSIC, "raina-weds-arjun", null));
        assertThat(view.keyId()).isEqualTo(PaymentService.FREE_TEST_KEY);
        verify(free.dependency(RazorpayGateway.class), never()).createOrder(anyLong(), anyString(), anyMap());

        ArgumentCaptor<InvitePayment> saved = ArgumentCaptor.forClass(InvitePayment.class);
        verify(free.dependency(InvitePaymentRepository.class)).save(saved.capture());
        InvitePayment p = saved.getValue();
        when(free.dependency(InvitePaymentRepository.class).lockById(p.getId())).thenReturn(Optional.of(p));
        free.instance().confirm(couple, p.getId(), "free_test", "free_test");
        assertThat(p.getStatus()).isEqualTo(com.dalai.llama.preprod.invitation.domain.PaymentStatus.PAID);
        verify(free.dependency(RazorpayGateway.class), never()).validSignature(anyString(), anyString(), anyString());
    }

    @Test
    void outsideFreeTestingAFreeTestProofIsRefused() {
        CheckoutView view = service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD, CardPlan.GUESTS, "raina-weds-arjun", null));
        assertThat(view.keyId()).isNotEqualTo(PaymentService.FREE_TEST_KEY);
        ArgumentCaptor<InvitePayment> saved = ArgumentCaptor.forClass(InvitePayment.class);
        verify(payments).save(saved.capture());
        InvitePayment p = saved.getValue();
        when(payments.lockById(p.getId())).thenReturn(Optional.of(p));
        assertThatThrownBy(() -> service.confirm(couple, p.getId(), "free_test", "free_test")).hasMessageContaining("couldn't confirm");
    }

    @Test
    void anEarlierLinkCardCountsAsCardPlusGuests() {
        inv.setPlan(CardPlan.LINK);
        service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.UPGRADE, CardPlan.VIDEO, null, null));
        assertThat(orderedAmount()).isEqualTo(50_000L);
    }

    @Test
    void aCardNeverMovesDownOrSideways() {
        inv.setPlan(CardPlan.VIDEO);
        assertThatThrownBy(() -> service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.UPGRADE, CardPlan.GUESTS, null, null)))
                .hasMessageContaining("already includes");
        assertThatThrownBy(() -> service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.UPGRADE, CardPlan.VIDEO, null, null)))
                .hasMessageContaining("already includes");
        verify(razorpay, never()).createOrder(anyLong(), anyString(), anyMap());
    }

    @Test
    void freeAndTheEarlierLinkPlanAreNotForSale() {
        assertThatThrownBy(() -> service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD, CardPlan.FREE, "raina-weds-arjun", null)))
                .hasMessageContaining("Choose a plan");
        assertThatThrownBy(() -> service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD, CardPlan.LINK, "raina-weds-arjun", null)))
                .hasMessageContaining("Choose a plan");
    }

    @Test
    void aCardOnAPlanIsNotSoldAgainButMovedUp() {
        inv.setPlan(CardPlan.FREE);
        assertThatThrownBy(() -> service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD, CardPlan.GUESTS, "x-weds-y", null)))
                .hasMessageContaining("move it up");
        verify(razorpay, never()).createOrder(anyLong(), anyString(), anyMap());
    }

    @Test
    void theTeamVideoAndTheSeparateCardVideoAreNoLongerSold() {
        assertThatThrownBy(() -> service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD, CardPlan.GUESTS, "raina-weds-arjun", "story-of-us")))
                .hasMessageContaining("video plan");
        assertThatThrownBy(() -> service.checkoutCard(couple, inv.getId(), new CardCheckoutRequest(PaymentPurpose.CARD_VIDEO, null, null, null)))
                .hasMessageContaining("video plans");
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
    void aPaidUpgradeMovesTheCardUpButAStaleOneNeverMovesItDown() {
        inv.setPlan(CardPlan.FREE);
        InvitePayment p = created(PaymentPurpose.UPGRADE, CardPlan.VIDEO, 199_900L);
        when(razorpay.validSignature("order_1", "pay_1", "sig")).thenReturn(true);
        service.confirm(couple, p.getId(), "pay_1", "sig");
        assertThat(inv.getPlan()).isEqualTo(CardPlan.VIDEO);

        InvitePayment stale = created(PaymentPurpose.UPGRADE, CardPlan.GUESTS, 149_900L);
        when(razorpay.validSignature("order_1", "pay_2", "sig")).thenReturn(true);
        service.confirm(couple, stale.getId(), "pay_2", "sig");
        assertThat(inv.getPlan()).isEqualTo(CardPlan.VIDEO);
    }

    @Test
    void anEarlierTargetlessUpgradeStillMeansCardPlusGuests() {
        inv.setPlan(CardPlan.LINK);
        InvitePayment p = created(PaymentPurpose.UPGRADE, null, 100_000L);
        when(razorpay.validSignature("order_1", "pay_1", "sig")).thenReturn(true);
        service.confirm(couple, p.getId(), "pay_1", "sig");
        assertThat(inv.getPlan()).isEqualTo(CardPlan.GUESTS);
    }

    @Test
    void anEarlierCardVideoPaymentStillUnlocksTheVideo() {
        InvitePayment p = created(PaymentPurpose.CARD_VIDEO, null, 259_900L);
        when(razorpay.validSignature("order_1", "pay_1", "sig")).thenReturn(true);

        service.confirm(couple, p.getId(), "pay_1", "sig");

        verify(mocked.dependency(CardVideoService.class)).markPaid(inv.getId(), p.getId());
        assertThat(inv.getStatus()).isNotEqualTo(InvitationStatus.PUBLISHED);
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
