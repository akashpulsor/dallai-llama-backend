package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InvitationMemberRepository;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.testsupport.MockedService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** The couple owns the card; a helper (their creator) edits it but never publishes or pays. */
class InvitationAccessTest {

    private final MockedService<InvitationService> mocked = MockedService.of(InvitationService.class,
            new InvitationProperties(), Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    private final InvitationService service = mocked.instance();
    private final UUID couple = UUID.randomUUID();
    private final UUID creator = UUID.randomUUID();
    private final UUID stranger = UUID.randomUUID();
    private Invitation inv;

    @BeforeEach
    void setUp() {
        inv = new Invitation();
        inv.setId(UUID.randomUUID());
        inv.setAccountId(couple);
        when(mocked.dependency(InvitationRepository.class).findById(inv.getId())).thenReturn(Optional.of(inv));
        when(mocked.dependency(InvitationMemberRepository.class).existsByInvitationIdAndAccountId(inv.getId(), creator)).thenReturn(true);
    }

    @Test
    void theCoupleAndTheirCreatorCanOpenTheCardAStrangerCannot() {
        assertThat(service.requireAccess(couple, inv.getId())).isSameAs(inv);
        assertThat(service.requireAccess(creator, inv.getId())).isSameAs(inv);
        assertThatThrownBy(() -> service.requireAccess(stranger, inv.getId()))
                .isInstanceOf(InvitationException.class).hasMessageContaining("not found");
    }

    @Test
    void onlyTheCoupleIsTheOwner() {
        assertThat(service.requireOwner(couple, inv.getId())).isSameAs(inv);
        assertThatThrownBy(() -> service.requireOwner(creator, inv.getId())).hasMessageContaining("Only the couple");
    }

    @Test
    void theComposedLookMustBeAnObjectOfSensibleSize() throws Exception {
        ObjectMapper json = new ObjectMapper();
        assertThat(InvitationService.design(json.readTree("{\"sections\":[\"couple\",\"events\"]}")))
                .isEqualTo("{\"sections\":[\"couple\",\"events\"]}");
        assertThat(InvitationService.design(json.readTree("null"))).isNull();
        assertThatThrownBy(() -> InvitationService.design(json.readTree("[1,2]"))).hasMessageContaining("object");
        assertThatThrownBy(() -> InvitationService.design(json.readTree("{\"x\":\"" + "a".repeat(20_001) + "\"}")))
                .hasMessageContaining("too large");
    }
}
