package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.CreatorRequestStatus;
import com.dalai.llama.preprod.invitation.domain.entity.CreatorRequest;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.repository.CreatorRequestRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A couple's "ask a creator" request: only creators see and take it, and only one creator wins. */
class CreatorRequestServiceTest {

    private final MockedService<CreatorRequestService> mocked = MockedService.of(CreatorRequestService.class,
            Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    private final CreatorRequestService service = mocked.instance();
    private final CreatorRequestRepository requests = mocked.dependency(CreatorRequestRepository.class);
    private final InviteAccountRepository accounts = mocked.dependency(InviteAccountRepository.class);
    private final InviteAccount creator = new InviteAccount();
    private final InviteAccount couple = new InviteAccount();
    private final Invitation inv = new Invitation();
    private final CreatorRequest request = new CreatorRequest();

    @BeforeEach
    void setUp() {
        creator.setId(UUID.randomUUID());
        creator.setCreatorUserId(UUID.randomUUID());
        couple.setId(UUID.randomUUID());
        couple.setEmail("raina@example.com");
        inv.setId(UUID.randomUUID());
        inv.setAccountId(couple.getId());
        inv.setBrideName("Raina");
        inv.setGroomName("Arjun");
        request.setId(UUID.randomUUID());
        request.setInvitationId(inv.getId());
        request.setStatus(CreatorRequestStatus.OPEN);
        when(accounts.findById(creator.getId())).thenReturn(Optional.of(creator));
        when(accounts.findById(couple.getId())).thenReturn(Optional.of(couple));
        when(requests.findById(request.getId())).thenReturn(Optional.of(request));
        when(mocked.dependency(InvitationRepository.class).findById(inv.getId())).thenReturn(Optional.of(inv));
        when(mocked.dependency(MemberService.class).nameOf(creator.getId())).thenReturn("Rohit");
    }

    @Test
    void takingARequestMakesTheCreatorAnEditorAndTellsTheCouple() {
        when(requests.take(eq(request.getId()), eq(creator.getId()), any())).thenReturn(1);

        service.take(creator.getId(), request.getId());

        verify(mocked.dependency(MemberService.class)).ensureEditor(inv, creator.getId());
        verify(mocked.dependency(InviteMailer.class)).sendCreatorAssigned("raina@example.com", "Rohit", "Raina & Arjun");
    }

    @Test
    void theSecondCreatorToTakeItIsTurnedAway() {
        when(requests.take(eq(request.getId()), eq(creator.getId()), any())).thenReturn(0);

        assertThatThrownBy(() -> service.take(creator.getId(), request.getId())).hasMessageContaining("Another creator");
        verify(mocked.dependency(MemberService.class), never()).ensureEditor(any(), any());
    }

    @Test
    void aCoupleAccountCannotSeeOrTakeRequests() {
        assertThatThrownBy(() -> service.open(couple.getId())).hasMessageContaining("Only creators");
        assertThatThrownBy(() -> service.take(couple.getId(), request.getId())).hasMessageContaining("Only creators");
        verify(mocked.dependency(InviteMailer.class), never()).sendCreatorAssigned(anyString(), anyString(), anyString());
    }
}
