package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.config.EmailProperties;
import com.yahyaelomari.healthpack.notification.domain.Channel;
import com.yahyaelomari.healthpack.notification.domain.NotificationPreference;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.exception.NoAddressException;
import com.yahyaelomari.healthpack.notification.grpc.Contact;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/** Hands an email to the mail server. */
@Service
@RequiredArgsConstructor
public class EmailSender implements ChannelSender {

    private final JavaMailSender mail;
    private final MessageWriter writer;
    private final EmailProperties settings;

    @Override
    public Channel channel() {
        return Channel.EMAIL;
    }

    @Override
    public boolean isWanted(NotificationRequest request, NotificationPreference preference) {
        return request.getPriority() == Priority.CRITICAL || preference.isEmailEnabled();
    }

    @Override
    public void send(NotificationRequest request, Contact contact) {
        if (contact.email() == null) {
            throw new NoAddressException();
        }
        Email email = writer.email(request.getTemplate(), request.getVariables());
        String domain = settings.from().substring(settings.from().indexOf('@'));
        mail.send(message -> {
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(settings.from(), "HealthPack");
            helper.setTo(contact.email());
            helper.setSubject(email.subject());
            helper.setText(email.text(), email.html());
            // If the service stops before it has noted that the email left, it sends it again, and many
            // mailboxes show two emails with the same ID as one
            message.setHeader("Message-ID", "<" + request.getId() + domain + ">");
            message.setHeader("Auto-Submitted", "auto-generated"); // asks for no out-of-office replies
        });
    }
}
