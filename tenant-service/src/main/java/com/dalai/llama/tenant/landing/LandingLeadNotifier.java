package com.dalai.llama.tenant.landing;

import com.dalai.llama.tenant.leadmanagement.notify.PlatformMailer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Mails a landing-page lead to {@code landing-leads.notify-to} so it can be answered at once.
 * Sent off the request thread (PlatformMailer), with Reply-To set to the brand, so replying to the
 * mail answers them directly. */
@Slf4j
@Service
@RequiredArgsConstructor
public class LandingLeadNotifier {

    private final PlatformMailer mailer;
    private final LandingLeadProperties properties;

    public void notify(LandingLead lead) {
        String to = properties.notifyTo();
        if (to == null || to.isBlank()) {
            log.warn("Landing lead {} accepted but not mailed: landing-leads.notify-to is not set", lead.id());
            return;
        }
        mailer.sendAfterCommit(mailFor(lead, to));
    }

    PlatformMailer.Mail mailFor(LandingLead lead, String to) {
        String subject = "New video request: " + lead.name() + (present(lead.phoneNumber()) ? " (" + lead.phoneNumber() + ")" : "");
        String fields = Stream.of(
                        line("Name", lead.name()),
                        line("Email", lead.email()),
                        line("Phone", lead.phoneNumber()),
                        line("Country", lead.country()),
                        line("Product / link", lead.link()),
                        line("Package", lead.selectedPackage()),
                        line("Details", lead.message()),
                        line("Received", lead.createdAt()),
                        line("Came from", lead.referer()))
                .filter(line -> !line.isEmpty())
                .collect(Collectors.joining("\n"));
        String text = fields + "\n\nReply to this mail to answer " + lead.name() + " directly.\nLead id: " + lead.id();
        return new PlatformMailer.Mail(to, subject, text, null, Map.of("Reply-To", lead.email()));
    }

    private static String line(String label, String value) {
        return present(value) ? label + ": " + value : "";
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }
}
