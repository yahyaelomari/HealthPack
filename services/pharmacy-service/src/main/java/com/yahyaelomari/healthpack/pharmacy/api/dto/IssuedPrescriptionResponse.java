package com.yahyaelomari.healthpack.pharmacy.api.dto;

import com.yahyaelomari.healthpack.pharmacy.domain.PrescriptionStatus;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A new prescription, and what its practitioner has to know about it.
 *
 * @param daysSupply how many days the quantity lasts
 * @param warnings what the new drug and the others of the patient do to each other, the worst first. Not kept: it is
 *     true for the drugs of this moment
 */
public record IssuedPrescriptionResponse(
        UUID id,
        UUID encounterId,
        UUID patientId,
        UUID practitionerId,
        String code,
        String display,
        String dosage,
        int quantity,
        int daysSupply,
        int refills,
        PrescriptionStatus status,
        Instant issuedAt,
        @Nullable String overrideReason,
        long version,
        List<InteractionResponse> warnings) {}
