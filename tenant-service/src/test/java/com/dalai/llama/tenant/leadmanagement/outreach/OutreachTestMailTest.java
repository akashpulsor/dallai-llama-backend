package com.dalai.llama.tenant.leadmanagement.outreach;

import com.dalai.llama.tenant.leadmanagement.email.CreatorEmailMessage;
import com.dalai.llama.tenant.leadmanagement.email.CreatorEmailSender;
import com.dalai.llama.tenant.leadmanagement.email.EmailSendResult;
import com.dalai.llama.tenant.leadmanagement.outreach.OutreachDtos.PreviewRequest;
import com.dalai.llama.tenant.leadmanagement.outreach.OutreachDtos.PreviewView;
import com.dalai.llama.tenant.showcase.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** "Send me a test": the creator's own address gets the preview, marked [Test], at most five a day. */
class OutreachTestMailTest {

    private final UUID tenant = UUID.randomUUID();
    private final PreviewRequest request = new PreviewRequest(null, UUID.randomUUID(), null, null, null, null, null);
    private OutreachService outreach;
    private CreatorEmailSender sender;
    private MutableClock clock;
    private OutreachTestMail testMail;

    @BeforeEach
    void setUp() {
        outreach = mock(OutreachService.class);
        sender = mock(CreatorEmailSender.class);
        clock = new MutableClock(Instant.parse("2026-11-22T10:00:00Z"));
        testMail = new OutreachTestMail(outreach, sender, clock);
        when(outreach.preview(eq(tenant), any())).thenReturn(new PreviewView("Video ideas for your brand", "text", "<p>html</p>"));
        when(sender.send(any())).thenReturn(EmailSendResult.accepted(null));
    }

    @Test
    void mailsThePreviewToTheCreatorsOwnAddressMarkedAsATest() {
        OutreachTestMail.TestSent sent = testMail.send(tenant, " riya@example.com ", request);

        ArgumentCaptor<CreatorEmailMessage> mail = ArgumentCaptor.forClass(CreatorEmailMessage.class);
        verify(sender).send(mail.capture());
        assertThat(mail.getValue().to()).isEqualTo(List.of("riya@example.com"));
        assertThat(mail.getValue().subject()).isEqualTo("[Test] Video ideas for your brand");
        assertThat(mail.getValue().bodyHtml()).isEqualTo("<p>html</p>");
        assertThat(mail.getValue().fromCreatorId()).isEqualTo(tenant);
        assertThat(sent.sentTo()).isEqualTo("riya@example.com");
        assertThat(sent.leftToday()).isEqualTo(OutreachTestMail.DAILY_LIMIT - 1);
    }

    @Test
    void stopsAfterFiveADay_andStartsAgainTomorrow() {
        for (int i = 0; i < OutreachTestMail.DAILY_LIMIT; i++) testMail.send(tenant, "riya@example.com", request);
        assertThatThrownBy(() -> testMail.send(tenant, "riya@example.com", request)).hasMessageContaining("Try again tomorrow");

        clock.set(clock.instant().plus(Duration.ofDays(1)));
        assertThat(testMail.send(tenant, "riya@example.com", request).leftToday()).isEqualTo(OutreachTestMail.DAILY_LIMIT - 1);
    }

    @Test
    void aFailedSendDoesntCount_andNoAddressIsAClearError() {
        when(sender.send(any())).thenReturn(EmailSendResult.rejected("SMTP down"));
        assertThatThrownBy(() -> testMail.send(tenant, "riya@example.com", request)).isInstanceOf(IllegalStateException.class);
        when(sender.send(any())).thenReturn(EmailSendResult.accepted(null));
        assertThat(testMail.send(tenant, "riya@example.com", request).leftToday()).isEqualTo(OutreachTestMail.DAILY_LIMIT - 1);

        assertThatThrownBy(() -> testMail.send(tenant, null, request)).hasMessageContaining("no email address");
        verify(outreach, never()).preview(eq(UUID.randomUUID()), any());
    }
}
