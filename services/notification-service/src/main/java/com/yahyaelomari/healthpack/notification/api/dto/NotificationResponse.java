package com.yahyaelomari.healthpack.notification.api.dto;

import jakarta.annotation.Nullable;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationStatus;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        RecipientType recipientType,
        UUID recipientId,
        NotificationTemplate template,
        Priority priority,
        NotificationStatus status,
        Instant nextAttemptAt,
        Instant createdAt,
        @Nullable String correlationId) {

    public static NotificationResponse of(NotificationRequest request) {
        return new NotificationResponse(
                request.getId(),
                request.getRecipientType(),
                request.getRecipientId(),
                request.getTemplate(),
                request.getPriority(),
                request.getStatus(),
                request.getNextAttemptAt(),
                request.getCreatedAt(),
                request.getCorrelationId());
    }
}
