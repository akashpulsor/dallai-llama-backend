package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteEvent;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteEventRepository;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** The couple sets the running order of their functions; the card shows them in that order. */
class EventOrderTest {

    private final MockedService<InvitationService> mocked = MockedService.of(InvitationService.class,
            new InvitationProperties(), Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    private final InvitationService service = mocked.instance();
    private final UUID couple = UUID.randomUUID();
    private final List<InviteEvent> stored = new ArrayList<>();
    private Invitation inv;

    @BeforeEach
    void setUp() {
        inv = new Invitation();
        inv.setId(UUID.randomUUID());
        inv.setAccountId(couple);
        when(mocked.dependency(InvitationRepository.class).findById(inv.getId())).thenReturn(Optional.of(inv));
        InviteEventRepository events = mocked.dependency(InviteEventRepository.class);
        // Stands in for the database's ORDER BY sort_order, starts_at.
        when(events.findByInvitationIdOrderBySortOrderAscStartsAtAsc(inv.getId())).thenAnswer(a -> stored.stream()
                .sorted(Comparator.comparingInt(InviteEvent::getSortOrder).thenComparing(InviteEvent::getStartsAt)).toList());
        when(events.findById(any())).thenAnswer(a -> stored.stream().filter(e -> e.getId().equals(a.getArgument(0))).findFirst());
    }

    private InviteEvent event(String title, int sortOrder, String startsAt) {
        InviteEvent e = new InviteEvent();
        e.setId(UUID.randomUUID());
        e.setInvitationId(inv.getId());
        e.setTitle(title);
        e.setSortOrder(sortOrder);
        e.setStartsAt(java.time.OffsetDateTime.parse(startsAt));
        stored.add(e);
        return e;
    }

    @Test
    void theCoupleChoosesTheOrderAndUnlistedFunctionsFollow() {
        InviteEvent haldi = event("Haldi", 0, "2027-02-10T10:00:00+05:30");
        InviteEvent wedding = event("Wedding", 0, "2027-02-11T19:00:00+05:30");
        InviteEvent sangeet = event("Sangeet", 0, "2027-02-09T19:00:00+05:30");

        var order = service.reorderEvents(couple, inv.getId(), List.of(wedding.getId(), haldi.getId()));

        assertThat(order).extracting(v -> v.title()).containsExactly("Wedding", "Haldi", "Sangeet");
    }

    @Test
    void untouchedOldCardsStillReadByDate() {
        event("Wedding", 0, "2027-02-11T19:00:00+05:30");
        event("Haldi", 0, "2027-02-10T10:00:00+05:30");
        assertThat(service.events(inv.getId())).extracting(InviteEvent::getTitle).containsExactly("Haldi", "Wedding");
    }

    @Test
    void aFunctionCannotBeListedTwice() {
        InviteEvent haldi = event("Haldi", 0, "2027-02-10T10:00:00+05:30");
        assertThatThrownBy(() -> service.reorderEvents(couple, inv.getId(), List.of(haldi.getId(), haldi.getId())))
                .hasMessageContaining("once");
    }
}
