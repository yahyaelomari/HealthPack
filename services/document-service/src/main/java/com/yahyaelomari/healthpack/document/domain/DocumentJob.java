package com.yahyaelomari.healthpack.document.domain;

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
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/** One document somebody asked for. It holds whom it is about, never their name. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "document_job")
public class DocumentJob {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 200)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 50)
    private DocumentType type;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "content", nullable = false, updatable = false)
    private Map<String, Object> content;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private JobStatus status;

    /** How often making it was tried. */
    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "correlation_id", updatable = false, length = 64)
    private String correlationId;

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
    public DocumentJob(
            String idempotencyKey,
            DocumentType type,
            UUID patientId,
            Map<String, Object> content,
            String correlationId) {
        this.idempotencyKey = Objects.requireNonNull(idempotencyKey, "idempotencyKey is required");
        this.type = Objects.requireNonNull(type, "type is required");
        this.patientId = Objects.requireNonNull(patientId, "patientId is required");
        this.content = Map.copyOf(Objects.requireNonNull(content, "content is required"));
        this.correlationId = correlationId;
        this.status = JobStatus.PENDING;
    }

    public boolean isComplete() {
        return status == JobStatus.COMPLETE;
    }

    public void complete() {
        requireNotComplete();
        attempts++;
        status = JobStatus.COMPLETE;
    }

    /** One try didn't work. Another one follows. */
    public void tryFailed() {
        requireNotComplete();
        attempts++;
        status = JobStatus.PENDING;
    }

    /** The last try didn't work either. */
    public void giveUp() {
        requireNotComplete();
        attempts++;
        status = JobStatus.FAILED;
    }

    private void requireNotComplete() {
        if (isComplete()) {
            throw new IllegalStateException("document job " + id + " is already complete");
        }
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof DocumentJob other && id != null && id.equals(other.id));
    }

    @Override
    public int hashCode() {
        return DocumentJob.class.hashCode();
    }

    @Override
    public String toString() {
        return "DocumentJob{id=" + id + ", type=" + type + ", status=" + status + "}";
    }
}
