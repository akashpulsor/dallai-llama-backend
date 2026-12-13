package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.RsvpAnswer;
import com.dalai.llama.preprod.invitation.domain.entity.Guest;
import com.dalai.llama.preprod.invitation.domain.entity.GuestGroup;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.dto.GuestDtos.RsvpRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.service.GuestService;
import com.dalai.llama.preprod.invitation.service.PublicInvitationService;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** Office friends must not see the family-only Haldi; strangers can't read an ended invitation. */
class GuestVisibilityTest {

    private final UUID haldi = UUID.randomUUID();
    private final UUID wedding = UUID.randomUUID();

    @Test
    void aGroupSeesOnlyItsTaggedEventsAndUngroupedGuestsSeeAll() {
        GuestGroup office = new GuestGroup();
        office.setId(UUID.randomUUID());
        office.setEventIds(Set.of(wedding));
        GuestGroup family = new GuestGroup();
        family.setId(UUID.randomUUID()); // no tags = every event
        Map<UUID, GuestGroup> groups = Map.of(office.getId(), office, family.getId(), family);

        Guest colleague = guestIn(office.getId());
        Guest cousin = guestIn(family.getId());
        Guest walkIn = guestIn(null);

        assertThat(GuestService.visibleTo(colleague, groups, wedding)).isTrue();
        assertThat(GuestService.visibleTo(colleague, groups, haldi)).isFalse();
        assertThat(GuestService.visibleTo(cousin, groups, haldi)).isTrue();
        assertThat(GuestService.visibleTo(walkIn, groups, haldi)).isTrue();
    }

    @Test
    void anEndedOrDraftInvitationIsNotShownToGuests() {
        MockedService<PublicInvitationService> mocked = MockedService.of(PublicInvitationService.class,
                Clock.fixed(Instant.parse("2027-06-01T00:00:00Z"), ZoneOffset.UTC));
        InvitationRepository invitations = mocked.dependency(InvitationRepository.class);
        Invitation ended = new Invitation();
        ended.setStatus(InvitationStatus.PUBLISHED);
        ended.setExpiresAt(OffsetDateTime.parse("2027-04-13T00:00:00Z"));
        when(invitations.findByHandle("priya-weds-rahul")).thenReturn(Optional.of(ended));
        Invitation draft = new Invitation();
        draft.setStatus(InvitationStatus.DRAFT);
        when(invitations.findByHandle("draft-one")).thenReturn(Optional.of(draft));

        assertThatThrownBy(() -> mocked.instance().view("priya-weds-rahul", null)).hasMessageContaining("has ended");
        assertThatThrownBy(() -> mocked.instance().view("draft-one", null)).hasMessageContaining("not found");
    }

    @Test
    void someoneFromTheSharedLinkMustSayWhoTheyAreToRsvp() {
        MockedService<PublicInvitationService> mocked = MockedService.of(PublicInvitationService.class,
                Clock.fixed(Instant.parse("2027-01-01T00:00:00Z"), ZoneOffset.UTC));
        Invitation live = new Invitation();
        live.setId(UUID.randomUUID());
        live.setStatus(InvitationStatus.PUBLISHED);
        live.setExpiresAt(OffsetDateTime.parse("2027-04-13T00:00:00Z"));
        when(mocked.dependency(InvitationRepository.class).findByHandle("priya-weds-rahul")).thenReturn(Optional.of(live));

        assertThatThrownBy(() -> mocked.instance().rsvp("priya-weds-rahul",
                new RsvpRequest(null, null, null, wedding, RsvpAnswer.YES, 2, null, null)))
                .isInstanceOf(InvitationException.class).hasMessageContaining("name and phone");
    }

    private static Guest guestIn(UUID groupId) {
        Guest g = new Guest();
        g.setGroupId(groupId);
        return g;
    }
}
