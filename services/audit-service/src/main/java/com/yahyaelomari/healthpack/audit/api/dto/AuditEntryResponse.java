package com.yahyaelomari.healthpack.audit.api.dto;

import com.yahyaelomari.healthpack.audit.domain.AuditEntry;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;

/**
 * @param subject the record that was changed
 * @param actor the login behind the request, or null when a scheduled job did it
 * @param correlationId finds the request in the logs
 */
public record AuditEntryResponse(
        long position,
        Instant occurredAt,
        String source,
        String type,
        UUID subject,
        @Nullable UUID patientId,
        @Nullable String actor,
        @Nullable String correlationId,
        String hash) {

    public static AuditEntryResponse of(AuditEntry entry) {
        return new AuditEntryResponse(
                entry.getPosition(),
                entry.getOccurredAt(),
                entry.getSource(),
                entry.getType(),
                entry.getSubject(),
                entry.getPatientId(),
                entry.getActor(),
                entry.getCorrelationId(),
                entry.getHash());
    }
}
