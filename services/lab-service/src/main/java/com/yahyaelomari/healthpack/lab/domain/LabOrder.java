package com.yahyaelomari.healthpack.lab.domain;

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
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** One panel or test that the laboratory has to do for a patient. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "lab_order")
public class LabOrder {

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

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, updatable = false)
    private Priority priority;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private OrderStatus status;

    @Column(name = "ordered_at", nullable = false, updatable = false)
    private Instant orderedAt;

    @Column(name = "cancel_reason")
    private String cancelReason;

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
    public LabOrder(
            UUID encounterId,
            UUID patientId,
            UUID practitionerId,
            String code,
            String display,
            Priority priority,
            Instant orderedAt) {
        this.encounterId = encounterId;
        this.patientId = patientId;
        this.practitionerId = practitionerId;
        this.code = code;
        this.display = display;
        this.priority = priority;
        this.orderedAt = orderedAt;
        this.status = OrderStatus.ORDERED;
    }

    /** Only while the laboratory hasn't answered: what was measured stays in the record. */
    public void cancel(String reason) {
        if (status != OrderStatus.ORDERED) {
            throw new StatusConflictException("Lab order " + id + " is " + status + " and can't be cancelled");
        }
        status = OrderStatus.CANCELLED;
        cancelReason = reason;
    }

    /** The laboratory has answered. */
    public void markResulted() {
        if (status != OrderStatus.ORDERED) {
            throw new StatusConflictException("Lab order " + id + " is " + status + " and takes no more results");
        }
        status = OrderStatus.RESULTED;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof LabOrder order && id != null && id.equals(order.id));
    }

    @Override
    public int hashCode() {
        return LabOrder.class.hashCode();
    }

    @Override
    public String toString() {
        return "LabOrder{id=" + id + ", status=" + status + "}";
    }
}
