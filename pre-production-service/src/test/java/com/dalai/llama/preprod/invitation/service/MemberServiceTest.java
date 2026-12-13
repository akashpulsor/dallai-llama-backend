package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InvitationMember;
import com.dalai.llama.preprod.invitation.domain.entity.InviteAccount;
import com.dalai.llama.preprod.invitation.dto.MemberDtos.AddMemberRequest;
import com.dalai.llama.preprod.invitation.dto.MemberDtos.HandoverRequest;
import com.dalai.llama.preprod.invitation.repository.InvitationMemberRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.repository.InviteAccountRepository;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A creator makes the card and hands it to the couple, or the couple adds their creator. */
class MemberServiceTest {

    private final MockedService<MemberService> mocked = MockedService.of(MemberService.class,
            Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    private final MemberService service = mocked.instance();
    private final InviteAccountRepository accounts = mocked.dependency(InviteAccountRepository.class);
    private final InvitationMemberRepository members = mocked.dependency(InvitationMemberRepository.class);
    private final UUID creator = UUID.randomUUID();
    private Invitation inv;

    @BeforeEach
    void setUp() {
        inv = new Invitation();
        inv.setId(UUID.randomUUID());
        inv.setAccountId(creator);
        inv.setBrideName("Raina");
        inv.setGroomName("Arjun");
        when(mocked.dependency(InvitationService.class).requireOwner(creator, inv.getId())).thenReturn(inv);
        when(accounts.save(any())).thenAnswer(i -> {
            InviteAccount a = i.getArgument(0);
            if (a.getId() == null) a.setId(UUID.randomUUID());
            return a;
        });
    }

    @Test
    void handoverMakesTheCoupleTheOwnerAndKeepsTheCreatorAsEditor() {
        when(accounts.findByEmailIgnoreCase("raina@example.com")).thenReturn(Optional.empty());

        service.handover(creator, inv.getId(), new HandoverRequest(" Raina@Example.com ", "Raina", "98765 43210"));

        ArgumentCaptor<InviteAccount> created = ArgumentCaptor.forClass(InviteAccount.class);
        verify(accounts).save(created.capture());
        assertThat(created.getValue().getEmail()).isEqualTo("raina@example.com");
        assertThat(created.getValue().getPhone()).isEqualTo("9876543210");
        assertThat(inv.getAccountId()).isEqualTo(created.getValue().getId());
        ArgumentCaptor<InvitationMember> editor = ArgumentCaptor.forClass(InvitationMember.class);
        verify(members).save(editor.capture());
        assertThat(editor.getValue().getAccountId()).isEqualTo(creator);
        verify(mocked.dependency(InviteMailer.class)).sendCardAccess(eq("raina@example.com"), anyString(), eq("Raina & Arjun"), eq(true));
    }

    @Test
    void aPublishedCardIsNeverHandedOver() {
        inv.setPublishedAt(OffsetDateTime.parse("2026-12-12T10:00:00Z"));
        assertThatThrownBy(() -> service.handover(creator, inv.getId(), new HandoverRequest("raina@example.com", null, null)))
                .hasMessageContaining("published");
        verify(mocked.dependency(InvitationRepository.class), never()).save(any());
    }

    @Test
    void addingTheSameHelperTwiceDoesNothingTheSecondTime() {
        InviteAccount helper = new InviteAccount();
        helper.setId(UUID.randomUUID());
        helper.setEmail("maker@example.com");
        when(accounts.findByEmailIgnoreCase("maker@example.com")).thenReturn(Optional.of(helper));
        when(members.existsByInvitationIdAndAccountId(inv.getId(), helper.getId())).thenReturn(true);

        service.add(creator, inv.getId(), new AddMemberRequest("maker@example.com", null));

        verify(members, never()).save(any());
        verify(mocked.dependency(InviteMailer.class), never()).sendCardAccess(anyString(), anyString(), anyString(), anyBoolean());
    }

    @Test
    void aCoupleFromACreatorsSharedLinkGetsThatCreatorAsHelper() {
        // Here the card's owner ("creator" in this test's setup) is the couple who opened the link.
        UUID coupleId = creator;
        InviteAccount shared = new InviteAccount();
        shared.setId(UUID.randomUUID());
        shared.setCreatorUserId(UUID.randomUUID());
        when(accounts.findById(shared.getId())).thenReturn(Optional.of(shared));

        service.joinFromSharedLink(coupleId, inv.getId(), shared.getId());

        ArgumentCaptor<InvitationMember> editor = ArgumentCaptor.forClass(InvitationMember.class);
        verify(members).save(editor.capture());
        assertThat(editor.getValue().getAccountId()).isEqualTo(shared.getId());
    }

    @Test
    void aSharedLinkNamingSomeoneWhoIsNotACreatorAddsNobody() {
        InviteAccount stranger = new InviteAccount();
        stranger.setId(UUID.randomUUID());
        when(accounts.findById(stranger.getId())).thenReturn(Optional.of(stranger));

        service.joinFromSharedLink(creator, inv.getId(), stranger.getId());
        service.joinFromSharedLink(creator, inv.getId(), UUID.randomUUID());

        verify(members, never()).save(any());
    }
}
