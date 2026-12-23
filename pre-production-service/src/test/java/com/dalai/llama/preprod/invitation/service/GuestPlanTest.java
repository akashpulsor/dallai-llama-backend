package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.CardPlan;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.entity.Guest;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.GuestRequest;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.GuestView;
import com.dalai.llama.preprod.invitation.repository.GuestRepository;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The guest list by plan: a free card lists up to 100 guests (names and WhatsApp numbers) who all get
 * the shared card; card + guest management (and the video plans) lists any number, each with their own card. */
class GuestPlanTest {

    private final MockedService<GuestService> mocked = MockedService.of(GuestService.class,
            new InvitationProperties(), new InviteTokens(), Clock.fixed(Instant.parse("2026-12-23T10:00:00Z"), ZoneOffset.UTC));
    private final GuestService service = mocked.instance();
    private final GuestRepository guests = mocked.dependency(GuestRepository.class);
    private final UUID couple = UUID.randomUUID();
    private Invitation inv;

    @BeforeEach
    void setUp() {
        inv = new Invitation();
        inv.setId(UUID.randomUUID());
        inv.setAccountId(couple);
        inv.setStatus(InvitationStatus.PUBLISHED);
        inv.setHandle("priya-weds-rahul");
        when(mocked.dependency(InvitationService.class).requireEditable(couple, inv.getId())).thenReturn(inv);
        when(guests.save(any())).thenAnswer(a -> {
            Guest g = a.getArgument(0);
            if (g.getId() == null) g.setId(UUID.randomUUID());
            return g;
        });
    }

    private static GuestRequest guest(String name) {
        return new GuestRequest(name, "9833333333", null, null, 1);
    }

    @Test
    void aFreeCardTakesTheHundredthGuestButNotTheHundredAndFirst() {
        inv.setPlan(CardPlan.FREE);
        when(guests.countByInvitationId(inv.getId())).thenReturn(99L);
        service.add(couple, inv.getId(), List.of(guest("Neha")));

        when(guests.countByInvitationId(inv.getId())).thenReturn(100L);
        assertThatThrownBy(() -> service.add(couple, inv.getId(), List.of(guest("Ravi"))))
                .hasMessageContaining("holds 100 guests");
        assertThatThrownBy(() -> service.importCsv(couple, inv.getId(), "Ravi,9844444444"))
                .hasMessageContaining("holds 100 guests");
    }

    @Test
    void thePaidPlansAndADraftListAnyNumber() {
        when(guests.countByInvitationId(inv.getId())).thenReturn(5_000L);
        for (CardPlan plan : new CardPlan[]{null, CardPlan.GUESTS, CardPlan.VIDEO, CardPlan.VIDEO_MUSIC}) {
            inv.setPlan(plan);
            service.add(couple, inv.getId(), List.of(guest("Neha")));
        }
    }

    @Test
    void onlyGuestManagementGivesEachGuestTheirOwnCard() {
        inv.setPlan(CardPlan.FREE);
        GuestView free = service.add(couple, inv.getId(), List.of(guest("Neha"))).get(0);
        assertThat(free.personalUrl()).isNull();
        assertThat(free.phone()).isEqualTo("9833333333");

        for (CardPlan plan : new CardPlan[]{CardPlan.GUESTS, CardPlan.VIDEO, CardPlan.VIDEO_MUSIC}) {
            inv.setPlan(plan);
            GuestView paid = service.add(couple, inv.getId(), List.of(guest("Neha"))).get(0);
            assertThat(paid.personalUrl()).startsWith("https://dalaillama.in/w/priya-weds-rahul?g=");
        }
    }

    @Test
    void aFreeCardCanMarkTheSharedCardSentOnWhatsappOnceItIsLive() {
        inv.setPlan(CardPlan.FREE);
        Guest g = new Guest();
        g.setId(UUID.randomUUID());
        g.setInvitationId(inv.getId());
        g.setName("Neha");
        when(guests.findById(g.getId())).thenReturn(Optional.of(g));

        assertThat(service.markSent(couple, inv.getId(), g.getId()).sentAt()).isNotNull();

        inv.setHandle(null);
        g.setSentAt(null);
        assertThatThrownBy(() -> service.markSent(couple, inv.getId(), g.getId())).hasMessageContaining("Publish");
        verify(guests, never()).delete(any());
    }
}
