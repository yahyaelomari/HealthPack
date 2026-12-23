package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.config.EmailProperties;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/** Hands an email to the mail server. */
@Service
@RequiredArgsConstructor
public class EmailSender {

    private final JavaMailSender mail;
    private final EmailProperties settings;

    /**
     * @param requestId becomes the email's own ID. If the service stops before it has noted that the email
     *     left, it sends it again, and many mailboxes then show the two as one
     * @throws org.springframework.mail.MailException when the mail server didn't take it
     */
    public void send(UUID requestId, String to, Email email) {
        String domain = settings.from().substring(settings.from().indexOf('@'));
        mail.send(message -> {
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(settings.from(), "HealthPack");
            helper.setTo(to);
            helper.setSubject(email.subject());
            helper.setText(email.text(), email.html());
            message.setHeader("Message-ID", "<" + requestId + domain + ">");
            message.setHeader("Auto-Submitted", "auto-generated"); // asks for no out-of-office replies
        });
    }
}
