package com.yahyaelomari.healthpack.clinical.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** One line of the view {@code timeline_entry}, which puts all that happened to a patient in one list. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Immutable
@Table(name = "timeline_entry")
public class TimelineEntry {

    /** Of the visit, observation, condition or lab order. */
    @Id
    @Column(name = "id")
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind")
    private TimelineKind kind;

    @Column(name = "patient_id")
    private UUID patientId;

    @Column(name = "encounter_id")
    private UUID encounterId;

    @Column(name = "practitioner_id")
    private UUID practitionerId;

    @Column(name = "happened_at")
    private Instant happenedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "visit_type")
    private EncounterType visitType;

    /** An {@link EncounterStatus}, a {@link ClinicalStatus} or a {@link LabOutcome}. An observation has none. */
    @Column(name = "status")
    private String status;

    @Column(name = "code")
    private String code;

    /** Why the patient came, or what the code means. */
    @Column(name = "text")
    private String text;

    @Column(name = "value")
    private BigDecimal value;

    @Column(name = "unit")
    private String unit;
}
