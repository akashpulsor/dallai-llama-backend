package com.dalai.llama.tenant.landing;

import com.dalai.llama.tenant.leadmanagement.notify.PlatformMailer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class LandingLeadNotifierTest {

    private final PlatformMailer mailer = mock(PlatformMailer.class);
    private final LandingLead lead = new LandingLead("lead-1", "Riya Shah", "riya@brand.in", "+91 98765 43210", "India",
            "https://brand.in/serum", "30-second Reels ad, Hindi + English", null, "https://dalaillama.in/", "2026-12-08T10:00:00Z");

    @Test
    void mailsTheOwnerWithEveryFieldAndReplyToTheBrand() {
        new LandingLeadNotifier(mailer, new LandingLeadProperties("s", "owner@example.com", 300)).notify(lead);

        ArgumentCaptor<PlatformMailer.Mail> sent = ArgumentCaptor.forClass(PlatformMailer.Mail.class);
        verify(mailer).sendAfterCommit(sent.capture());
        PlatformMailer.Mail mail = sent.getValue();
        assertThat(mail.to()).isEqualTo("owner@example.com");
        assertThat(mail.subject()).isEqualTo("New video request: Riya Shah (+91 98765 43210)");
        assertThat(mail.headers()).containsEntry("Reply-To", "riya@brand.in");
        assertThat(mail.text()).contains("riya@brand.in", "+91 98765 43210", "India", "https://brand.in/serum",
                "30-second Reels ad, Hindi + English", "lead-1");
        assertThat(mail.text()).doesNotContain("Package:");
    }

    @Test
    void acceptsButMailsNobodyWhenNoRecipientIsSet() {
        new LandingLeadNotifier(mailer, new LandingLeadProperties("s", "", 300)).notify(lead);
        verify(mailer, never()).sendAfterCommit(any());
    }
}
