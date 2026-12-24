package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.config.EmailProperties;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.stereotype.Service;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

/** Turns a template and its variables into something to read. The wording is in email.properties. */
@Service
@RequiredArgsConstructor
public class MessageWriter {

    private static final Locale LANGUAGE = Locale.ENGLISH;
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("EEEE d MMMM yyyy 'at' HH:mm '('VV')'", LANGUAGE);

    private final MessageSource wording;
    private final ITemplateEngine html;
    private final EmailProperties settings;

    /** Short, because it is paid by length, and without a name, because it can show on a locked phone. */
    public String sms(NotificationTemplate template, Map<String, String> variables) {
        return say(template, "sms", values(template, variables));
    }

    public Email email(NotificationTemplate template, Map<String, String> variables) {
        String subject = say(template, "subject");
        String message = say(template, "message", values(template, variables));
        String button = say(template, "button");
        String footer = say(template, "footer");
        String link = settings.webUrl().resolve(template.page()).toString();

        Context page = new Context(
                LANGUAGE,
                Map.of("subject", subject, "message", message, "button", button, "link", link, "footer", footer));
        String text = String.join("\n\n", message, button + ": " + link, footer);
        return new Email(subject, text, html.process("email", page));
    }

    /** The {0}, {1} and {2} of the wording. */
    private Object[] values(NotificationTemplate template, Map<String, String> variables) {
        String subject = say(template, "subject");
        return switch (template) {
            case APPOINTMENT_BOOKED, APPOINTMENT_MOVED, APPOINTMENT_CANCELLED, APPOINTMENT_REMINDER ->
                new Object[] {subject, variables.get(NotificationTemplate.PRACTITIONER), timeIn(variables)};
            case LAB_RESULT_CRITICAL -> new Object[] {subject, variables.get(NotificationTemplate.LAB_ORDER)};
            case CHAT_MESSAGE -> new Object[] {subject};
            case PAYMENT_RECEIVED -> new Object[] {subject, variables.get(NotificationTemplate.INVOICE)};
        };
    }

    private static String timeIn(Map<String, String> variables) {
        return Instant.parse(variables.get(NotificationTemplate.STARTS_AT))
                .atZone(ZoneId.of(variables.get(NotificationTemplate.TIME_ZONE)))
                .format(TIME);
    }

    /** The template's own wording if it has one, and otherwise the one for all. */
    private String say(NotificationTemplate template, String part, Object... values) {
        String[] keys = {template + "." + part, part};
        return wording.getMessage(new DefaultMessageSourceResolvable(keys, values), LANGUAGE);
    }
}
