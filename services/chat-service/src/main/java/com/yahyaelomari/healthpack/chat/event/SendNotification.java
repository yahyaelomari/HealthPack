package com.yahyaelomari.healthpack.chat.event;

import com.yahyaelomari.healthpack.chat.domain.Side;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The command that notification-service takes from the queue {@code notify.send}. It has its own copy of
 * this record; what both must match is the example in healthpack-proto, {@code messages/notify-send.json}.
 */
record SendNotification(
        String dedupeKey,
        Side recipientType,
        UUID recipientId,
        String template,
        String priority,
        Map<String, String> variables,
        Instant expiresAt) {}
