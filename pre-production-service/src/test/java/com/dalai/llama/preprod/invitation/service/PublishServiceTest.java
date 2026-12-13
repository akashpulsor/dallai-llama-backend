package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import com.dalai.llama.preprod.invitation.domain.EventType;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteEvent;
import com.dalai.llama.preprod.invitation.domain.entity.InviteTemplate;
import com.dalai.llama.preprod.invitation.dto.InvitationDtos.PublishRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.InvitationRepository;
import com.dalai.llama.preprod.invitation.service.InvitationService;
import com.dalai.llama.preprod.invitation.service.InviteHandlePolicy;
import com.dalai.llama.preprod.invitation.service.InviteTokens;
import com.dalai.llama.preprod.invitation.service.PublishService;
import com.dalai.llama.preprod.invitation.service.TemplateService;
import com.dalai.llama.preprod.invitation.service.WalletService;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Publishing claims the link, charges the wallet and sets how long the link lives. */
class PublishServiceTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-13T10:00:00Z");
    private final MockedService<PublishService> mocked = MockedService.of(PublishService.class,
            new InvitationProperties(), new InviteHandlePolicy(), new InviteTokens(),
            Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    private final PublishService publish = mocked.instance();
    private final InvitationRepository invitations = mocked.dependency(InvitationRepository.class);
    private final InvitationService invitationService = mocked.dependency(InvitationService.class);
    private final TemplateService templates = mocked.dependency(TemplateService.class);
    private final WalletService wallet = mocked.dependency(WalletService.class);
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
        when(invitationService.requireEditable(account, inv.getId())).thenReturn(inv);
        when(invitationService.requireAccess(account, inv.getId())).thenReturn(inv);
        when(invitationService.events(inv.getId())).thenReturn(List.of(wedding));
        InviteTemplate premium = new InviteTemplate();
        premium.setName("Temple Gold");
        premium.setPricePaise(20_000);
        when(templates.requireLive("temple-gold", TemplateKind.INVITATION)).thenReturn(premium);
        when(invitations.findByHandle(anyString())).thenReturn(Optional.empty());
    }

    @Test
    void publishesChargesPublishPlusPremiumAndLivesSixtyDaysAfterTheLastEvent() {
        publish.publish(account, inv.getId(), new PublishRequest("Priya Weds Rahul", "key-1"));

        verify(wallet).charge(eq(account), eq(ChargeAction.PUBLISH), eq(199_900L + 20_000L), eq(inv.getId()), eq("publish:key-1"), anyString());
        assertThat(inv.getHandle()).isEqualTo("priya-weds-rahul");
        assertThat(inv.getStatus()).isEqualTo(InvitationStatus.PUBLISHED);
        assertThat(inv.getPublishedAt()).isEqualTo(NOW);
        assertThat(inv.getExpiresAt()).isEqualTo(wedding.getStartsAt().plusDays(60));
    }

    @Test
    void aTakenHandleIsRefusedWithSuggestionsAndNothingIsCharged() {
        Invitation other = new Invitation();
        other.setId(UUID.randomUUID());
        when(invitations.findByHandle("priya-weds-rahul")).thenReturn(Optional.of(other));

        assertThatThrownBy(() -> publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-2")))
                .isInstanceOf(InvitationException.class)
                .hasMessageContaining("is taken").hasMessageContaining("priya-weds-rahul-2027");
        verify(wallet, never()).charge(any(), any(), any(Long.class), any(), any(), any());
    }

    @Test
    void cannotPublishWithoutNamesAndAnEvent() {
        inv.setGroomName(" ");
        when(invitationService.events(inv.getId())).thenReturn(List.of());

        assertThatThrownBy(() -> publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-3")))
                .hasMessageContaining("groom's name").hasMessageContaining("at least one event");
        verify(wallet, never()).charge(any(), any(), any(Long.class), any(), any(), any());
    }

    @Test
    void clickingPublishAgainOnTheSameLinkChargesNothingMore() {
        inv.setStatus(InvitationStatus.PUBLISHED);
        inv.setHandle("priya-weds-rahul");

        publish.publish(account, inv.getId(), new PublishRequest("priya-weds-rahul", "key-4"));
        verify(wallet, never()).charge(any(), any(), any(Long.class), any(), any(), any());
    }
}
