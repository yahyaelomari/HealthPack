package com.yahyaelomari.healthpack.lab.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/** One value that the laboratory measured. It never changes. */
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Entity
@Table(name = "lab_result")
public class LabResult {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "lab_order_id", nullable = false, updatable = false)
    private UUID labOrderId;

    @Column(name = "code", nullable = false, updatable = false)
    private String code;

    @Column(name = "display", nullable = false, updatable = false)
    private String display;

    @Column(name = "value", nullable = false, updatable = false)
    private BigDecimal value;

    @Column(name = "unit", nullable = false, updatable = false)
    private String unit;

    @Column(name = "reference_low", updatable = false)
    private BigDecimal referenceLow;

    @Column(name = "reference_high", updatable = false)
    private BigDecimal referenceHigh;

    @Column(name = "measured_at", nullable = false, updatable = false)
    private Instant measuredAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
}
