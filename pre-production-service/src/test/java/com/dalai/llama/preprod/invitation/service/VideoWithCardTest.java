package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import com.dalai.llama.preprod.invitation.domain.JobStatus;
import com.dalai.llama.preprod.invitation.domain.TemplateKind;
import com.dalai.llama.preprod.invitation.domain.entity.Invitation;
import com.dalai.llama.preprod.invitation.domain.entity.InviteTemplate;
import com.dalai.llama.preprod.invitation.domain.entity.VideoJob;
import com.dalai.llama.preprod.invitation.repository.VideoJobRepository;
import com.dalai.llama.preprod.testsupport.MockedService;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A video bought with the card is already paid: it is queued for our team, who are told what to make and by when. */
class VideoWithCardTest {

    private final InvitationProperties properties = new InvitationProperties();
    private final MockedService<VideoService> mocked;
    private final VideoService service;

    VideoWithCardTest() {
        properties.setOpsEmail("ops@example.com");
        mocked = MockedService.of(VideoService.class, properties, Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC));
        service = mocked.instance();
    }

    @Test
    void theVideoIsQueuedAndOurTeamIsToldToMakeItWithin24Hours() {
        Invitation inv = new Invitation();
        inv.setId(UUID.randomUUID());
        inv.setBrideName("Raina");
        inv.setGroomName("Arjun");
        InviteTemplate design = new InviteTemplate();
        design.setCode("story-of-us");
        design.setName("Story of Us");
        when(mocked.dependency(TemplateService.class).requireLive("story-of-us", TemplateKind.VIDEO)).thenReturn(design);
        when(mocked.dependency(MediaService.class).list(inv.getId())).thenReturn(List.of());
        when(mocked.dependency(VideoJobRepository.class).save(any(VideoJob.class))).thenAnswer(a -> {
            VideoJob j = a.getArgument(0);
            j.setId(UUID.randomUUID());
            return j;
        });

        VideoJob job = service.queueWithCard(inv, "story-of-us", 150_000L);

        assertThat(job.getStatus()).isEqualTo(JobStatus.QUEUED);
        assertThat(job.getCostPaise()).isEqualTo(150_000L);
        assertThat(job.getChargeEntryId()).isNull(); // paid at checkout, never from the wallet
        verify(mocked.dependency(InviteMailer.class)).sendVideoToMake(eq("ops@example.com"), any(), eq("Story of Us"), eq(job.getId()),
                eq(inv.getId()), any(), anyList(), eq(OffsetDateTime.parse("2026-12-18T10:00:00Z")));
    }
}
