package com.dalai.llama.tenant.leadmanagement.outreach;

import com.dalai.llama.tenant.leadmanagement.email.CreatorEmailMessage;
import com.dalai.llama.tenant.leadmanagement.email.CreatorEmailSender;
import com.dalai.llama.tenant.leadmanagement.email.EmailSendResult;
import com.dalai.llama.tenant.leadmanagement.outreach.OutreachDtos.PreviewRequest;
import com.dalai.llama.tenant.leadmanagement.outreach.OutreachDtos.PreviewView;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** "Send me a test": the creator gets the exact mail a brand would, at their own sign-in address.
 * It is the preview (no tracking pixel, no unsubscribe token, plain links), so it uses no mail
 * allowance, starts no cooldown and never shows in analytics. At most {@link #DAILY_LIMIT} a day per
 * creator, counted in memory (one replica; a restart only resets the count). */
@Service
public class OutreachTestMail {

    static final int DAILY_LIMIT = 5;
    static final String SUBJECT_PREFIX = "[Test] ";

    public record TestSent(String sentTo, int leftToday) {
    }

    private final OutreachService outreach;
    private final CreatorEmailSender sender;
    private final Clock clock;
    private final Map<String, Integer> sentToday = new ConcurrentHashMap<>();

    @Autowired
    public OutreachTestMail(OutreachService outreach, CreatorEmailSender sender, Clock clock) {
        this.outreach = outreach;
        this.sender = sender;
        this.clock = clock;
    }

    public TestSent send(UUID tenantId, String ownEmail, PreviewRequest request) {
        if (ownEmail == null || !ownEmail.contains("@")) {
            throw new IllegalArgumentException("Your account has no email address to send the test to");
        }
        String today = "|" + LocalDate.now(clock.withZone(ZoneOffset.UTC));
        String key = tenantId + today;
        int used = sentToday.getOrDefault(key, 0);
        if (used >= DAILY_LIMIT) throw new IllegalArgumentException("You've sent " + DAILY_LIMIT + " tests today. Try again tomorrow.");

        PreviewView mail = outreach.preview(tenantId, request);
        EmailSendResult result = sender.send(CreatorEmailMessage.builder()
                .fromCreatorId(tenantId).to(List.of(ownEmail.trim())).subject(SUBJECT_PREFIX + mail.subject())
                .bodyText(mail.text()).bodyHtml(mail.html()).build());
        if (!result.accepted()) throw new IllegalStateException("The test mail couldn't be sent right now. Try again in a few minutes.");

        sentToday.keySet().removeIf(k -> !k.endsWith(today));
        sentToday.merge(key, 1, Integer::sum);
        return new TestSent(ownEmail.trim(), DAILY_LIMIT - used - 1);
    }
}
