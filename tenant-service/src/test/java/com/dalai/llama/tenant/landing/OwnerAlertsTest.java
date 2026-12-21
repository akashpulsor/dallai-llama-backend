package com.dalai.llama.tenant.landing;

import com.dalai.llama.tenant.leadmanagement.brand.BrandContact;
import com.dalai.llama.tenant.leadmanagement.inquiry.BrandInquiry;
import com.dalai.llama.tenant.leadmanagement.notify.PlatformMailer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OwnerAlertsTest {

    private final PlatformMailer mailer = mock(PlatformMailer.class);
    private final OwnerAlerts alerts = new OwnerAlerts(mailer, new LandingLeadProperties("s", "owner@example.com", 300));

    private PlatformMailer.Mail sent() {
        ArgumentCaptor<PlatformMailer.Mail> mail = ArgumentCaptor.forClass(PlatformMailer.Mail.class);
        verify(mailer).sendAfterCommit(mail.capture());
        return mail.getValue();
    }

    @Test
    void landingLeadIsMailedWithEveryFieldAndReplyToTheBrand() {
        alerts.landingLead(new LandingLead("lead-1", "Riya Shah", "riya@brand.in", "+91 98765 43210", "India",
                "https://brand.in/serum", "30-second Reels ad, Hindi + English", null, "https://dalaillama.in/", "2026-12-08T10:00:00Z"));

        PlatformMailer.Mail mail = sent();
        assertThat(mail.to()).isEqualTo("owner@example.com");
        assertThat(mail.subject()).isEqualTo("New campaign enquiry: Riya Shah (+91 98765 43210)");
        assertThat(mail.headers()).containsEntry("Reply-To", "riya@brand.in");
        assertThat(mail.text()).contains("riya@brand.in", "India", "https://brand.in/serum", "30-second Reels ad, Hindi + English", "lead-1")
                .doesNotContain("Package:");
    }

    @Test
    void phoneOnlyLeadIsStillMailedWithoutAReplyTo() {
        alerts.landingLead(new LandingLead("lead-2", "STUDIO HELP - Asha", null, "9876543210", "India",
                "", "Wants help making the card", null, "https://dalaillama.in/invite-studio", "2026-12-21T10:00:00Z"));

        PlatformMailer.Mail mail = sent();
        assertThat(mail.headers()).doesNotContainKey("Reply-To");
        assertThat(mail.subject()).contains("9876543210");
        assertThat(mail.text()).contains("Wants help making the card").doesNotContain("Email:");
    }

    @Test
    void brandVideoRequestIsMailedNamingTheCompanyAndWhatTheyWant() {
        BrandContact brand = mock(BrandContact.class);
        when(brand.getContactName()).thenReturn("Riya Shah");
        when(brand.getCompanyName()).thenReturn("Glow Labs");
        when(brand.getEmail()).thenReturn("riya@glowlabs.in");
        when(brand.getPhone()).thenReturn("+91 98765 43210");
        BrandInquiry inquiry = mock(BrandInquiry.class);
        UUID id = UUID.randomUUID();
        when(inquiry.getId()).thenReturn(id);
        when(inquiry.getSource()).thenReturn(BrandInquiry.Source.LANDING);
        when(inquiry.getMessage()).thenReturn("Launch ad for our vitamin C serum");
        when(inquiry.getDurationSeconds()).thenReturn(30);
        when(inquiry.getUtmSource()).thenReturn("google");

        alerts.brandRequest(brand, inquiry);

        PlatformMailer.Mail mail = sent();
        assertThat(mail.subject()).isEqualTo("New video request: Glow Labs (+91 98765 43210)");
        assertThat(mail.headers()).containsEntry("Reply-To", "riya@glowlabs.in");
        assertThat(mail.text()).contains("Riya Shah", "riya@glowlabs.in", "Request a video (dalaillama.in)",
                "Launch ad for our vitamin C serum", "30 seconds", "Campaign: google", id.toString());
    }

    @Test
    void nothingIsMailedWhenNoRecipientIsSet() {
        OwnerAlerts unconfigured = new OwnerAlerts(mailer, new LandingLeadProperties("s", "", 300));
        unconfigured.landingLead(new LandingLead("l", "A", "a@b.in", null, null, null, null, null, null, null));
        verify(mailer, never()).sendAfterCommit(any());
    }
}
