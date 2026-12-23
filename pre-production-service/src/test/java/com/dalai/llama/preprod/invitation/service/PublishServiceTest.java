package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.AccountRelation;
import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.EventType;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.entity.InviteTemplate;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.domain.entity.InviteEvent;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.PublishRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.GuestRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.invitation.service.InvitationService;
import com.dalai.llama.preprod.invitation.service.InviteHandlePolicy;
import com.dalai.llama.preprod.invitation.service.InviteTokens;
import com.dalai.llama.preprod.invitation.service.PublishService;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Publishing claims the link and sets how long it lives: a paid card, or free (plan FREE) for a
 * signed-up couple with a phone; a guest's card never goes live. */
class PublishServiceTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-13T10:00:00Z");
    private final InvitationProperties properties = new InvitationProperties();
    private final MockedService<PublishService> mocked = MockedService.of(PublishService.class,
            properties, new InviteHandlePolicy(), new InviteTokens(),
            Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    private final PublishService publish = mocked.instance();
    private final InvitationRepository invitations = mocked.dependency(InvitationRepository.class);
    private final InvitationService invitationService = mocked.dependency(InvitationService.class);
    private final InviteAccountRepository accounts = mocked.dependency(InviteAccountRepository.class);
    private final TemplateService templates = mocked.dependency(TemplateService.class);
    private final InviteTemplate design = new InviteTemplate();
    private final UUID account = UUID.randomUUID();
    private Invitation inv;
    private InviteEvent wedding;

    @BeforeEach
    void setUp() {
        inv = new Invitation();
        inv.setId(UUID.randomUUID());
        inv.setAccountId(account);
        inv.setStatus(InvitationStatus.DRAFT);
        inv.setTemplateCode("temple-gold");
        inv.setBrideName("Priya");
        inv.setGroomName("Rahul");
        wedding = new InviteEvent();
        wedding.setType(EventType.WEDDING);
        wedding.setStartsAt(OffsetDateTime.parse("2027-02-12T18:00:00+05:30"));
        inv.setPlan(CardPlan.LINK); // paid
        when(invitationService.requireEditable(account, inv.getId())).thenReturn(inv);
        when(invitations.findById(inv.getId())).thenReturn(Optional.of(inv));
        when(invitationService.requireAccess(account, inv.getId())).thenReturn(inv);
        when(invitationService.events(inv.getId())).thenReturn(List.of(wedding));
        when(invitations.findByHandle(anyString())).thenReturn(Optional.empty());
        when(templates.requireLive("temple-gold", TemplateKind.INVITATION)).thenReturn(design);
    }

    @Test
    void aPaidCardGoesLiveSixtyDaysPastTheLastEvent() {
        publish.publish(account, inv.getId(), new PublishRequest("Priya Weds Rahul", "key-1"));

        assertThat(inv.getHandle()).isEqualTo("priya-weds-rahul");
        assertThat(inv.getStatus()).isEqualTo(InvitationStatus.PUBLISHED);
        assertThat(inv.getPublishedAt()).isEqualTo(NOW);
        assertThat(inv.getExpiresAt()).isEqualTo(wedding.getStartsAt().plusDays(60));
    }

    @Test
    void aSignedUpCoupleWithAPhonePublishesFreeOnTheFreePlan() {
        inv.setPlan(null);
        when(accounts.findById(account)).thenReturn(Optional.of(couple(false, "Priya", "+919800000000")));

        publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-0"));

        assertThat(inv.getPlan()).isEqualTo(CardPlan.FREE);
        assertThat(inv.getStatus()).isEqualTo(InvitationStatus.PUBLISHED);
        assertThat(inv.getHandle()).isEqualTo("priya-weds-rahul");
    }

    @Test
    void aGuestOrAnAccountWithoutAPhoneCannotPublishFree() {
        inv.setPlan(null);
        for (InviteAccount who : List.of(couple(true, "Priya", "+919800000000"), couple(false, "Priya", null), couple(false, "Priya", " "))) {
            when(accounts.findById(account)).thenReturn(Optional.of(who));
            assertThatThrownBy(() -> publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-0")))
                    .hasMessageContaining("Sign up with your email and WhatsApp number");
        }
        assertThat(inv.getPlan()).isNull();
        assertThat(inv.getStatus()).isEqualTo(InvitationStatus.DRAFT);
    }

    @Test
    void aDesignWithItsOwnPriceIsNeverPublishedFree() {
        inv.setPlan(null);
        design.setPricePaise(49_900L);
        when(accounts.findById(account)).thenReturn(Optional.of(couple(false, "Priya", "+919800000000")));

        assertThatThrownBy(() -> publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-0")))
                .hasMessageContaining("paid design");
        assertThat(inv.getPlan()).isNull();
    }

    @Test
    void aFreeCardHoldsAtMostAHundredGuests() {
        inv.setPlan(null);
        when(accounts.findById(account)).thenReturn(Optional.of(couple(false, "Priya", "+919800000000")));
        when(mocked.dependency(GuestRepository.class).countByInvitationId(inv.getId())).thenReturn(101L);

        assertThatThrownBy(() -> publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-0")))
                .hasMessageContaining("holds 100 guests");
        assertThat(inv.getPlan()).isNull();

        when(mocked.dependency(GuestRepository.class).countByInvitationId(inv.getId())).thenReturn(100L);
        publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-0"));
        assertThat(inv.getPlan()).isEqualTo(CardPlan.FREE);
    }

    private static InviteAccount couple(boolean guest, String name, String phone) {
        InviteAccount a = new InviteAccount();
        a.setGuest(guest);
        a.setName(name);
        a.setPhone(phone);
        a.setRelation(AccountRelation.FAMILY);
        a.setEmail("priya@example.com");
        return a;
    }

    @Test
    void aFreeCardNeedsThePublishersNameAndWhoTheyAreToTheCouple() {
        inv.setPlan(null);
        InviteAccount noRelation = couple(false, "Priya", "+919800000000");
        noRelation.setRelation(null);
        for (InviteAccount who : List.of(noRelation, couple(false, " ", "+919800000000"), couple(false, null, "+919800000000"))) {
            when(accounts.findById(account)).thenReturn(Optional.of(who));
            assertThatThrownBy(() -> publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-0")))
                    .hasMessageContaining("your name and who you are to the couple");
        }
        assertThat(inv.getPlan()).isNull();
        verifyNoInteractions(mocked.dependency(InviteMailer.class));
    }

    @Test
    void aFreeCardGoingLiveTellsOpsWhoToCall() {
        inv.setPlan(null);
        properties.setOpsEmail("ops@example.com");
        when(accounts.findById(account)).thenReturn(Optional.of(couple(false, "Priya", "+919800000000")));
        when(invitationService.url(inv)).thenReturn("https://dalaillama.in/w/priya-weds-rahul");

        publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-0"));

        verify(mocked.dependency(InviteMailer.class)).sendFreeCardLead("ops@example.com", new InviteMailer.FreeCardLead(
                "Priya", "FAMILY", "+919800000000", "priya@example.com", "Priya & Rahul", "https://dalaillama.in/w/priya-weds-rahul"));
    }

    @Test
    void aPaidCardGoingLiveSendsNoLead() {
        properties.setOpsEmail("ops@example.com");
        publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-1"));
        verifyNoInteractions(mocked.dependency(InviteMailer.class));
    }

    @Test
    void aTakenHandleIsRefusedWithSuggestions() {
        Invitation other = new Invitation();
        other.setId(UUID.randomUUID());
        when(invitations.findByHandle("priya-weds-rahul")).thenReturn(Optional.of(other));

        assertThatThrownBy(() -> publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-2")))
                .isInstanceOf(InvitationException.class)
                .hasMessageContaining("is taken").hasMessageContaining("priya-weds-rahul-2027");
    }

    @Test
    void cannotTakeMoneyWithoutNamesAndAnEvent() {
        inv.setGroomName(" ");
        when(invitationService.events(inv.getId())).thenReturn(List.of());

        assertThatThrownBy(() -> publish.requireReadyToPay(inv, "priya-weds-rahul"))
                .hasMessageContaining("groom's name").hasMessageContaining("at least one event");
    }

    @Test
    void publishingAgainOnTheSameLinkIsHarmless() {
        inv.setStatus(InvitationStatus.PUBLISHED);
        inv.setHandle("priya-weds-rahul");

        assertThat(publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-4"))).isNull(); // view of a mocked service
        assertThat(inv.getHandle()).isEqualTo("priya-weds-rahul");
    }
}
