package com.yahyaelomari.healthpack.notification.event;

import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The command on the queue {@code notify.send}. Senders have their own copy of this record; what both must
 * match is the example in healthpack-proto, {@code messages/notify-send.json}.
 *
 * @param dedupeKey the same for every copy of one message, so that it is sent once
 * @param expiresAt after this moment it is no longer worth sending, or null
 */
public record SendNotification(
        String dedupeKey,
        RecipientType recipientType,
        UUID recipientId,
        NotificationTemplate template,
        Priority priority,
        Map<String, String> variables,
        Instant expiresAt) {

    public SendNotification {
        Objects.requireNonNull(dedupeKey, "dedupeKey is required");
        Objects.requireNonNull(recipientType, "recipientType is required");
        Objects.requireNonNull(recipientId, "recipientId is required");
        Objects.requireNonNull(template, "template is required");
        priority = priority == null ? Priority.ROUTINE : priority;
        variables = variables == null ? Map.of() : Map.copyOf(variables);
        if (!variables.keySet().containsAll(template.variables())) {
            throw new IllegalArgumentException(template + " needs " + template.variables());
        }
    }
}
