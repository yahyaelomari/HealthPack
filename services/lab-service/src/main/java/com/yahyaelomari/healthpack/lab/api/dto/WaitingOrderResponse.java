package com.yahyaelomari.healthpack.lab.api.dto;

import com.yahyaelomari.healthpack.lab.domain.Priority;
import java.time.Instant;
import java.util.UUID;

/**
 * What the laboratory has to know to do its work.
 *
 * @param id comes back in OBR-2 of the message with the results
 * @param patientId comes back in PID-3, so that mixed up tubes are noticed
 * @param code LOINC
 */
public record WaitingOrderResponse(
        UUID id, UUID patientId, String code, String display, Priority priority, Instant orderedAt) {}
