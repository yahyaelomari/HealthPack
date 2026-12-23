package com.yahyaelomari.healthpack.clinical.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** That the results of a lab order are there. It never changes, and the values themselves are in lab-service. */
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@Table(name = "lab_report")
public class LabReport {

    @Id
    @Column(name = "lab_order_id", nullable = false, updatable = false)
    private UUID labOrderId;

    @Column(name = "encounter_id", nullable = false, updatable = false)
    private UUID encounterId;

    /** LOINC, for the test or the panel that was ordered. */
    @Column(name = "code", nullable = false, updatable = false)
    private String code;

    @Column(name = "display", nullable = false, updatable = false)
    private String display;

    /** Null when nobody can say. */
    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", updatable = false)
    private LabOutcome outcome;

    @Column(name = "reported_at", nullable = false, updatable = false)
    private Instant reportedAt;
}
