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

    @Override
    public void sendLoginCode(String toEmail, String code, int validMinutes) {
        if (sender == null) {
            log.warn("invitation.mail.host is not set; login code for {} is {} (development only)", toEmail, code);
            return;
        }
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
            helper.setFrom(new InternetAddress(mail.getFrom(), mail.getFromName(), "UTF-8"));
            helper.setTo(toEmail);
            helper.setSubject(code + " is your Dalai Llama invitation code");
            helper.setText("""
                    Your code to sign in to your wedding invitation studio:

                        %s

                    It works for %d minutes. If you did not ask for it, ignore this mail.

                    Dalai Llama Invitations
                    """.formatted(code, validMinutes));
            sender.send(message);
        } catch (Exception ex) {
            log.error("Could not mail invitation login code to {}", toEmail, ex);
            throw com.dalai.llama.preprod.invitation.exception.InvitationException.upstream("Could not send the code, please try again");
        }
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
