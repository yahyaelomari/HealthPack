package com.yahyaelomari.healthpack.lab.domain;

import jakarta.annotation.Nullable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

    /** The one of the order, which never changes. It is here too, so that a patient's results are found quickly. */
    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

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

    /** Null when nobody can say. */
    @Enumerated(EnumType.STRING)
    @Column(name = "flag", updatable = false)
    private Flag flag;

    @Column(name = "measured_at", nullable = false, updatable = false)
    private Instant measuredAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** The patient is in danger now. */
    public boolean isCritical() {
        return flag != null && flag.isCritical();
    }

    /**
     * Compares a value with everything that is known about it. Whoever sees the bigger problem wins: a laboratory may
     * know something about the sample that we don't, and some laboratories never mark a dangerous value.
     *
     * @param laboratory what the laboratory says about it, if it does
     */
    @Nullable
    public static Flag judge(
            BigDecimal value,
            @Nullable BigDecimal referenceLow,
            @Nullable BigDecimal referenceHigh,
            @Nullable CriticalLimit limit,
            @Nullable Flag laboratory) {
        Flag flag = Flag.worse(Flag.of(value, referenceLow, referenceHigh, Flag.LOW, Flag.HIGH), laboratory);
        if (limit == null) {
            return flag;
        }
        Flag critical = Flag.of(value, limit.below(), limit.above(), Flag.CRITICAL_LOW, Flag.CRITICAL_HIGH);
        // Not in danger doesn't mean normal
        return critical == Flag.NORMAL ? flag : critical;
    }
}
