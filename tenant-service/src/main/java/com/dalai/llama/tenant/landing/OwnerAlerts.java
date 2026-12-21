package com.dalai.llama.tenant.landing;

import com.dalai.llama.tenant.leadmanagement.brand.BrandContact;
import com.dalai.llama.tenant.leadmanagement.inquiry.BrandInquiry;
import com.dalai.llama.tenant.leadmanagement.notify.PlatformMailer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Mails the owner ({@code landing-leads.notify-to}) the moment a brand reaches out, so it can be
 * answered at once: a landing-page "Send campaign details" lead, or a video request from any form
 * (landing, guest, a creator's page). Sent off the request thread by PlatformMailer, after the
 * request's transaction commits, with Reply-To set to the brand so a reply answers them directly. */
@Slf4j
@Service
@RequiredArgsConstructor
public class OwnerAlerts {

    private final PlatformMailer mailer;
    private final LandingLeadProperties properties;

    public void landingLead(LandingLead lead) {
        send(lead.id(), mailForLead(lead));
    }

    public void brandRequest(BrandContact brand, BrandInquiry inquiry) {
        send(inquiry.getId().toString(), mailForRequest(brand, inquiry));
    }

    private void send(String ref, MailParts parts) {
        String to = properties.notifyTo();
        if (to == null || to.isBlank()) {
            log.warn("Owner alert for {} not mailed: landing-leads.notify-to is not set", ref);
            return;
        }
        // No email (a phone-only lead): no Reply-To, the mail still goes so the phone can be called.
        Map<String, String> headers = parts.replyTo() == null || parts.replyTo().isBlank() ? Map.of() : Map.of("Reply-To", parts.replyTo());
        mailer.sendAfterCommit(new PlatformMailer.Mail(to, parts.subject(), parts.text(), null, headers));
    }

    record MailParts(String subject, String text, String replyTo) {
    }

    MailParts mailForLead(LandingLead lead) {
        String text = lines(
                line("Name", lead.name()),
                line("Email", lead.email()),
                line("Phone", lead.phoneNumber()),
                line("Country", lead.country()),
                line("Product / link", lead.link()),
                line("Package", lead.selectedPackage()),
                line("Details", lead.message()),
                line("Received", lead.createdAt()),
                line("Came from", lead.referer()))
                + "\n\nFrom the \"Send campaign details\" form on dalaillama.in."
                + "\nReply to this mail to answer " + lead.name() + " directly.\nLead id: " + lead.id();
        return new MailParts(subject("New campaign enquiry", lead.name(), lead.phoneNumber()), text, lead.email());
    }

    MailParts mailForRequest(BrandContact brand, BrandInquiry inquiry) {
        String who = present(brand.getCompanyName()) ? brand.getCompanyName() : brand.getContactName();
        String text = lines(
                line("Name", brand.getContactName()),
                line("Company", brand.getCompanyName()),
                line("Email", brand.getEmail()),
                line("Phone", brand.getPhone()),
                line("Website", brand.getWebsiteUrl()),
                line("Sent from", inquiry.getSource() == BrandInquiry.Source.LANDING ? "Request a video (dalaillama.in)" : "a creator's page"),
                line("Industry", text(inquiry.getIndustry())),
                line("Product", inquiry.getProductName()),
                line("Budget", text(inquiry.getBudgetBand())),
                line("Timeline", text(inquiry.getTimeline())),
                line("Length", inquiry.getDurationSeconds() == null ? null : inquiry.getDurationSeconds() + " seconds"),
                line("Languages", inquiry.getLanguages()),
                line("What it should do", inquiry.getMessage()),
                line("Campaign", join(inquiry.getUtmSource(), inquiry.getUtmCampaign())))
                + "\n\nReply to this mail to answer " + brand.getContactName() + " directly.\nRequest id: " + inquiry.getId();
        return new MailParts(subject("New video request", who, brand.getPhone()), text, brand.getEmail());
    }

    private static String subject(String what, String who, String phone) {
        return what + ": " + who + (present(phone) ? " (" + phone + ")" : "");
    }

    private static String lines(String... lines) {
        return Stream.of(lines).filter(l -> !l.isEmpty()).collect(Collectors.joining("\n"));
    }

    private static String line(String label, String value) {
        return present(value) ? label + ": " + value : "";
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private static String join(String a, String b) {
        return Stream.of(a, b).filter(OwnerAlerts::present).collect(Collectors.joining(" / "));
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
