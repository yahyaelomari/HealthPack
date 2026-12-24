package com.yahyaelomari.healthpack.billing.event;

import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * The command that notification-service takes from the queue {@code notify.send}. It has its own copy of this record;
 * what both must match is the example in healthpack-proto, {@code messages/notify-send.json}.
 */
public record SendNotification(
        String dedupeKey,
        String recipientType,
        UUID recipientId,
        String template,
        String priority,
        Map<String, String> variables,
        @Nullable Instant expiresAt) {}
