package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.MediaKind;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteMedia;
import com.dalai.llama.preprod.invitation.domain.entity.InviteTemplate;
import com.dalai.llama.preprod.invitation.domain.entity.PortraitJob;
import com.dalai.llama.preprod.invitation.dto.StudioDtos.PortraitRequest;
import com.dalai.llama.preprod.invitation.exception.InvitationException;
import com.dalai.llama.preprod.invitation.repository.PortraitJobRepository;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The ₹1,999 card is one thing; every AI image pack is paid from the wallet before it runs. */
class PortraitChargeTest {

    private final MockedService<PortraitService> mocked = MockedService.of(PortraitService.class,
            new InvitationProperties(), Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    private final UUID account = UUID.randomUUID();      // who orders: here the couple's creator
    private final UUID couple = UUID.randomUUID();       // who owns the card and pays
    private final UUID photo = UUID.randomUUID();
    private Invitation inv;

    @BeforeEach
    void setUp() {
        inv = new Invitation();
        inv.setId(UUID.randomUUID());
        inv.setStatus(InvitationStatus.DRAFT);
        inv.setAccountId(couple);
        when(mocked.dependency(InvitationService.class).requireEditable(account, inv.getId())).thenReturn(inv);
        InviteTemplate style = new InviteTemplate();
        style.setCode("royal-rajput-couple");
        style.setName("Royal Rajput");
        style.setSpec("{\"prompt\":\"royal\"}");
        when(mocked.dependency(TemplateService.class).requireLive("royal-rajput-couple", TemplateKind.PORTRAIT)).thenReturn(style);
        InviteMedia face = new InviteMedia();
        face.setKind(MediaKind.COUPLE);
        when(mocked.dependency(MediaService.class).require(inv.getId(), photo)).thenReturn(face);
        when(mocked.dependency(PortraitJobRepository.class).save(any())).thenAnswer(i -> {
            PortraitJob j = i.getArgument(0);
            j.setId(UUID.randomUUID());
            return j;
        });
    }

    private PortraitRequest request() {
        return new PortraitRequest("royal-rajput-couple", List.of(photo), true, "k-1");
    }

    @Test
    void everyPackIsChargedToTheCouplesWalletEvenWhenTheirCreatorOrders() {
        mocked.instance().start(account, inv.getId(), request());
        verify(mocked.dependency(WalletService.class)).charge(eq(couple), eq(ChargeAction.PORTRAIT_PACK), eq(14_900L),
                eq(inv.getId()), eq("portrait:k-1"), anyString());
    }

    @Test
    void anEmptyWalletStopsThePackBeforeAnyJobIsCreated() {
        when(mocked.dependency(WalletService.class).charge(any(), any(), any(Long.class), any(), any(), any()))
                .thenThrow(InvitationException.paymentRequired("This needs Rs 149; your wallet has Rs 0."));
        assertThatThrownBy(() -> mocked.instance().start(account, inv.getId(), request())).hasMessageContaining("Rs 149");
        verify(mocked.dependency(PortraitJobRepository.class), never()).save(any());
    }
}
