package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.ChargeAction;
import com.dalai.llama.preprod.invitation.domain.InvitationStatus;
import com.dalai.llama.preprod.invitation.domain.JobStatus;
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
import org.springframework.http.HttpStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** ₹1,999 includes 3 portrait packs; nothing AI runs on an invitation that hasn't been paid for. */
class PortraitAllowanceTest {

    private final MockedService<PortraitService> mocked = MockedService.of(PortraitService.class,
            new InvitationProperties(), Clock.fixed(Instant.parse("2026-12-13T10:00:00Z"), ZoneOffset.UTC));
    private final UUID account = UUID.randomUUID();
    private final UUID photo = UUID.randomUUID();
    private Invitation inv;

    @BeforeEach
    void setUp() {
        inv = new Invitation();
        inv.setId(UUID.randomUUID());
        inv.setStatus(InvitationStatus.PUBLISHED);
        inv.setPublishedAt(OffsetDateTime.parse("2026-12-12T10:00:00Z"));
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
        return new PortraitRequest("royal-rajput-couple", List.of(photo), true, "k-" + UUID.randomUUID());
    }

    @Test
    void anUnpublishedInvitationCannotOrderPortraits() {
        inv.setPublishedAt(null);
        inv.setStatus(InvitationStatus.DRAFT);
        assertThatThrownBy(() -> mocked.instance().start(account, inv.getId(), request()))
                .isInstanceOf(InvitationException.class)
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.PAYMENT_REQUIRED);
        verify(mocked.dependency(PortraitJobRepository.class), never()).save(any());
    }

    @Test
    void theFirstThreePacksAreIncludedAndTheFourthIsCharged() {
        PortraitJobRepository jobs = mocked.dependency(PortraitJobRepository.class);
        WalletService wallet = mocked.dependency(WalletService.class);

        when(jobs.countByInvitationIdAndStatusNot(inv.getId(), JobStatus.FAILED)).thenReturn(2L);
        mocked.instance().start(account, inv.getId(), request());
        verify(wallet).charge(eq(account), eq(ChargeAction.PORTRAIT_PACK), eq(0L), eq(inv.getId()), anyString(), anyString());

        when(jobs.countByInvitationIdAndStatusNot(inv.getId(), JobStatus.FAILED)).thenReturn(3L);
        mocked.instance().start(account, inv.getId(), request());
        verify(wallet).charge(eq(account), eq(ChargeAction.PORTRAIT_PACK), eq(14_900L), eq(inv.getId()), anyString(), anyString());
    }
}
