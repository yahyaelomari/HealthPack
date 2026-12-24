package com.yahyaelomari.healthpack.document.domain;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.UUID;

/**
 * One drug that a pharmacist may hand out.
 *
 * @param practitionerId who prescribed it
 * @param daysSupply how many days the quantity lasts
 * @param refills how often it can be handed out again after the first time
 * @param timeZone the clinic's, to show the day in
 */
public record Prescription(
        UUID practitionerId,
        String drug,
        String dosage,
        int quantity,
        int daysSupply,
        int refills,
        Instant issuedAt,
        ZoneId timeZone)
        implements DocumentContent {

    public Prescription {
        Objects.requireNonNull(practitionerId, "practitionerId is required");
        Objects.requireNonNull(drug, "drug is required");
        Objects.requireNonNull(dosage, "dosage is required");
        Objects.requireNonNull(issuedAt, "issuedAt is required");
        Objects.requireNonNull(timeZone, "timeZone is required");
    }

    public ZonedDateTime issued() {
        return issuedAt.atZone(timeZone);
    }
}
