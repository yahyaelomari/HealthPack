package com.yahyaelomari.healthpack.document.api.dto;

import com.yahyaelomari.healthpack.document.domain.DocumentJob;
import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.JobStatus;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;

/** @param correlationId finds everything about this job in the logs of every service */
public record JobResponse(
        UUID id,
        DocumentType type,
        UUID patientId,
        JobStatus status,
        int attempts,
        @Nullable String correlationId,
        Instant createdAt,
        Instant updatedAt) {

    public static JobResponse of(DocumentJob job) {
        return new JobResponse(
                job.getId(),
                job.getType(),
                job.getPatientId(),
                job.getStatus(),
                job.getAttempts(),
                job.getCorrelationId(),
                job.getCreatedAt(),
                job.getUpdatedAt());
    }
}
