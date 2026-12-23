package com.yahyaelomari.healthpack.pharmacy.api.dto;

import com.yahyaelomari.healthpack.pharmacy.domain.PrescriptionStatus;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;
import lombok.With;

/**
 * @param code RxNorm
 * @param quantity how much is handed out at once
 * @param daysSupply how many days that lasts
 * @param refills how often it can be handed out again after the first time
 * @param refillsLeft how many of them the patient can still get
 * @param overrideReason why it was written although it must not be taken together with another drug. Practitioners and
 *     pharmacists see it, patients don't
 * @param cancelReason only for a cancelled prescription
 */
public record PrescriptionResponse(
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
        int refillsLeft,
        int timesDispensed,
        PrescriptionStatus status,
        Instant issuedAt,
        @With @Nullable String overrideReason,
        @Nullable String cancelReason,
        long version) {}
