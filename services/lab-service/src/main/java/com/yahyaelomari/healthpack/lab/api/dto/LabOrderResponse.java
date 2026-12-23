package com.yahyaelomari.healthpack.lab.api.dto;

import com.yahyaelomari.healthpack.lab.domain.OrderStatus;
import com.yahyaelomari.healthpack.lab.domain.Priority;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;

/**
 * @param code LOINC
 * @param cancelReason only for a cancelled order
 */
public record LabOrderResponse(
        UUID id,
        UUID encounterId,
        UUID patientId,
        UUID practitionerId,
        String code,
        String display,
        Priority priority,
        OrderStatus status,
        Instant orderedAt,
        @Nullable String cancelReason,
        long version) {}
