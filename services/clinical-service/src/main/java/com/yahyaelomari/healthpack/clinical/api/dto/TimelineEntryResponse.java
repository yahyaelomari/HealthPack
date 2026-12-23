package com.yahyaelomari.healthpack.clinical.api.dto;

import com.yahyaelomari.healthpack.clinical.domain.EncounterType;
import com.yahyaelomari.healthpack.clinical.domain.TimelineEntry;
import com.yahyaelomari.healthpack.clinical.domain.TimelineKind;
import jakarta.annotation.Nullable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * @param id of the visit, observation, condition or lab order. lab-service has the values of the order
 * @param visitType only for a visit
 * @param status of a visit or a condition. For a lab report NORMAL, ABNORMAL, CRITICAL, or nothing if nobody can say
 * @param text why the patient came, or what the code means
 * @param value only for an observation, like the unit
 */
public record TimelineEntryResponse(
        UUID id,
        TimelineKind kind,
        UUID encounterId,
        UUID practitionerId,
        Instant happenedAt,
        @Nullable EncounterType visitType,
        @Nullable String status,
        @Nullable String code,
        @Nullable String text,
        @Nullable BigDecimal value,
        @Nullable String unit) {

    public static TimelineEntryResponse of(TimelineEntry entry) {
        return new TimelineEntryResponse(
                entry.getId(),
                entry.getKind(),
                entry.getEncounterId(),
                entry.getPractitionerId(),
                entry.getHappenedAt(),
                entry.getVisitType(),
                entry.getStatus(),
                entry.getCode(),
                entry.getText(),
                entry.getValue(),
                entry.getUnit());
    }
}
