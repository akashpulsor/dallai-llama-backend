package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.config.InvitationProperties;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.util.Properties;

/** Sends login codes over SMTP. The JavaMailSender is built here and NOT exposed as a bean, so
 * Spring adds no mail health check that could mark this whole service unready. With no host
 * configured (local development) the code is logged instead. */
@Slf4j
@Component
public class SmtpInviteMailer implements InviteMailer {

    private final InvitationProperties.Mail mail;
    private final JavaMailSenderImpl sender;

    public SmtpInviteMailer(InvitationProperties properties) {
        this.mail = properties.getMail();
        this.sender = mail.getHost().isBlank() ? null : buildSender(mail);
    }

    private static final String STUDIO_URL = "https://dalaillama.in/invite-studio";

    @Override
    public void sendLoginCode(String toEmail, String code, int validMinutes) {
        if (sender == null) {
            log.warn("invitation.mail.host is not set; login code for {} is {} (development only)", toEmail, code);
            return;
        }
        try {
            send(toEmail, code + " is your Dalai Llama invitation code", """
                    Your code to sign in to your wedding invitation studio:

                        %s

                    It works for %d minutes. If you did not ask for it, ignore this mail.

                    Dalai Llama Invitations
                    """.formatted(code, validMinutes));
        } catch (Exception ex) {
            log.error("Could not mail invitation login code to {}", toEmail, ex);
            throw com.dalai.llama.preprod.invitation.exception.InvitationException.upstream("Could not send the code, please try again");
        }
    }

    @Override
    public void sendCardAccess(String toEmail, String byName, String couple, boolean owner) {
        String what = owner
                ? "%s made the wedding invitation for %s and handed it to you. Check it, publish it, and send it to your guests.".formatted(byName, couple)
                : "%s added you to help with the wedding invitation for %s.".formatted(byName, couple);
        if (sender == null) {
            log.warn("invitation.mail.host is not set; would tell {}: {}", toEmail, what);
            return;
        }
        try {
            send(toEmail, "Wedding invitation for " + couple, """
                    %s

                    Open it here and sign in with this email address:
                    %s

                    Dalai Llama Invitations
                    """.formatted(what, STUDIO_URL));
        } catch (Exception ex) {
            log.error("Could not mail invitation access to {}", toEmail, ex); // the access itself is already saved
        }
    }

    @Override
    public void sendCreatorAssigned(String toEmail, String creatorName, String couple) {
        String what = "%s is making the wedding invitation for %s. You'll see their work in your studio as they go, and you publish it when you're happy.".formatted(creatorName, couple);
        if (sender == null) {
            log.warn("invitation.mail.host is not set; would tell {}: {}", toEmail, what);
            return;
        }
        try {
            send(toEmail, "A creator is making your wedding invitation", """
                    %s

                    Open your studio and sign in with this email address:
                    %s

                    Dalai Llama Invitations
                    """.formatted(what, STUDIO_URL));
        } catch (Exception ex) {
            log.error("Could not mail creator assignment to {}", toEmail, ex);
        }
    }

    @Override
    public void sendVideoToMake(String toEmail, String couple, String videoDesign, java.util.UUID jobId, java.util.UUID invitationId,
                                String cardLink, java.util.List<String> photoUrls, java.time.OffsetDateTime due) {
        String what = """
                %s bought their card with an invitation video (%s design). Make it by %s IST.

                Card: %s
                Invitation: %s
                Video job: %s
                Photos:
                %s

                When it's ready (vertical MP4):
                  infra-platform/invite-video.sh %s path/to/video.mp4
                """.formatted(couple, videoDesign,
                due.atZoneSameInstant(java.time.ZoneId.of("Asia/Kolkata")).format(java.time.format.DateTimeFormatter.ofPattern("d MMM, h:mm a")),
                cardLink == null ? "(not published yet)" : cardLink, invitationId, jobId,
                photoUrls.isEmpty() ? "  (none uploaded yet)" : "  " + String.join("\n  ", photoUrls), jobId);
        if (sender == null || toEmail == null || toEmail.isBlank()) {
            log.warn("invitation video to make (no ops mail set): {}", what);
            return;
        }
        try {
            send(toEmail, "Video to make by tomorrow: " + couple, what);
        } catch (Exception ex) {
            log.error("Could not mail the video job {} to {}", jobId, toEmail, ex);
        }
    }

    @Override
    public void sendVideoReady(String toEmail, String couple, String cardLink) {
        if (sender == null) {
            log.warn("invitation.mail.host is not set; would tell {} their video is ready", toEmail);
            return;
        }
        try {
            send(toEmail, "Your wedding invitation video is ready", """
                    The invitation video for %s is ready. It plays at the top of your card, and you can download it from your studio to send on WhatsApp on its own.

                    Your card: %s
                    Your studio: %s

                    Dalai Llama Invitations
                    """.formatted(couple, cardLink == null ? "(publish it from your studio)" : cardLink, STUDIO_URL));
        } catch (Exception ex) {
            log.error("Could not mail video ready to {}", toEmail, ex);
        }
    }

    @Override
    public void sendCardVideoReady(String toEmail, String couple, boolean paid) {
        if (sender == null) {
            log.warn("invitation.mail.host is not set; would tell {} their card video is ready", toEmail);
            return;
        }
        try {
            send(toEmail, "Your card video is ready", """
                    The video of the wedding card for %s is ready to watch.

                    Open your studio, then the "Card as video" tab: %s
                    %s

                    Dalai Llama Invitations
                    """.formatted(couple, STUDIO_URL, paid
                    ? "Download it there for WhatsApp status and family groups."
                    : "Like it? Choose the video plan there to download it for WhatsApp."));
        } catch (Exception ex) {
            log.error("Could not mail card video ready to {}", toEmail, ex);
        }
    }

    @Override
    public void sendFreeCardLead(String toEmail, FreeCardLead lead) {
        if (sender == null) {
            log.warn("invitation.mail.host is not set; would tell ops about the free card {}", lead.link());
            return;
        }
        try {
            send(toEmail, "Free card live: " + lead.couple() + " (call " + lead.name() + ")", """
                    A free card just went live. A call can move them up to a paid plan.

                    Name:      %s
                    They are:  %s
                    WhatsApp:  %s
                    Email:     %s

                    Card:      %s
                    Link:      %s
                    """.formatted(lead.name(), lead.relation(), lead.phone(), lead.email() == null ? "-" : lead.email(), lead.couple(), lead.link()));
        } catch (Exception ex) {
            log.error("Could not mail the free card lead for {}", lead.link(), ex);
        }
    }

    private void send(String to, String subject, String body) throws Exception {
        MimeMessage message = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
        helper.setFrom(new InternetAddress(mail.getFrom(), mail.getFromName(), "UTF-8"));
        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(body);
        sender.send(message);
    }

    private static JavaMailSenderImpl buildSender(InvitationProperties.Mail mail) {
        JavaMailSenderImpl s = new JavaMailSenderImpl();
        s.setHost(mail.getHost());
        s.setPort(mail.getPort());
        s.setUsername(mail.getUsername());
        s.setPassword(mail.getPassword());
        Properties p = s.getJavaMailProperties();
        p.put("mail.smtp.auth", "true");
        p.put(mail.getPort() == 465 ? "mail.smtp.ssl.enable" : "mail.smtp.starttls.enable", "true");
        p.put("mail.smtp.connectiontimeout", "10000");
        p.put("mail.smtp.timeout", "10000");
        p.put("mail.smtp.writetimeout", "10000");
        return s;
    }
}
