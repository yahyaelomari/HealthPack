package com.yahyaelomari.healthpack.pharmacy.domain;

import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** One drug that a practitioner prescribed to a patient, and how often it was handed out. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "prescription")
public class Prescription {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "encounter_id", nullable = false, updatable = false)
    private UUID encounterId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "practitioner_id", nullable = false, updatable = false)
    private UUID practitionerId;

    @Column(name = "code", nullable = false, updatable = false)
    private String code;

    @Column(name = "display", nullable = false, updatable = false)
    private String display;

    @Column(name = "dosage", nullable = false, updatable = false)
    private String dosage;

    @Column(name = "quantity", nullable = false, updatable = false)
    private int quantity;

    /** How many days that quantity lasts. */
    @Column(name = "days_supply", nullable = false, updatable = false)
    private int daysSupply;

    /** How often it can be handed out again after the first time. */
    @Column(name = "refills", nullable = false, updatable = false)
    private int refills;

    @Column(name = "times_dispensed", nullable = false)
    private int timesDispensed;

    /** Until when the patient has some of what was handed out. Null before the first time. */
    @Column(name = "supply_until")
    private Instant supplyUntil;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private PrescriptionStatus status;

    @Column(name = "issued_at", nullable = false, updatable = false)
    private Instant issuedAt;

    /** For the professionals only. Null when nothing spoke against the drug. */
    @Column(name = "override_reason", updatable = false)
    private String overrideReason;

    @Column(name = "cancel_reason")
    private String cancelReason;

    /**
     * A pharmacist sends back the one they saw. Of two requests that overlap, Hibernate stops the second one with it.
     */
    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Builder
    public Prescription(
            UUID encounterId,
            UUID patientId,
            UUID practitionerId,
            String code,
            String display,
            String dosage,
            int quantity,
            int daysSupply,
            int refills,
            Instant issuedAt,
            String overrideReason) {
        this.encounterId = encounterId;
        this.patientId = patientId;
        this.practitionerId = practitionerId;
        this.code = code;
        this.display = display;
        this.dosage = dosage;
        this.quantity = quantity;
        this.daysSupply = daysSupply;
        this.refills = refills;
        this.issuedAt = issuedAt;
        this.overrideReason = overrideReason;
        this.status = PrescriptionStatus.ACTIVE;
    }

    /**
     * Counts all days, also when less than the prescribed quantity is handed out: then the patient is thought to take it
     * for longer than they do, which is the safe side.
     *
     * @param start when the patient begins to take it: now, or later if there is some of the drug left from another
     *     prescription
     * @return which time this is. 1 is the first, everything after it is a refill
     */
    public int dispense(Instant start) {
        requireActive("handed out");
        timesDispensed++;
        // Whoever fetches a refill early uses up what is left first
        Instant begin = supplyUntil == null || supplyUntil.isBefore(start) ? start : supplyUntil;
        supplyUntil = begin.plus(Duration.ofDays(daysSupply));
        if (timesDispensed > refills) {
            status = PrescriptionStatus.COMPLETED;
        }
        return timesDispensed;
    }

    /** What was already handed out stays in the record. */
    public void cancel(String reason) {
        requireActive("cancelled");
        status = PrescriptionStatus.CANCELLED;
        cancelReason = reason;
    }

    /** How many refills the patient can still get. The first time isn't one. */
    public int getRefillsLeft() {
        if (status != PrescriptionStatus.ACTIVE) {
            return 0;
        }
        return timesDispensed == 0 ? refills : refills + 1 - timesDispensed;
    }

    private void requireActive(String change) {
        if (status != PrescriptionStatus.ACTIVE) {
            throw new StatusConflictException("Prescription " + id + " is " + status + " and can't be " + change);
        }
    }

    @Override
    public boolean equals(Object other) {
        return this == other
                || (other instanceof Prescription prescription && id != null && id.equals(prescription.id));
    }

    @Override
    public int hashCode() {
        return Prescription.class.hashCode();
    }

    @Override
    public String toString() {
        return "Prescription{id=" + id + ", status=" + status + "}";
    }
}
