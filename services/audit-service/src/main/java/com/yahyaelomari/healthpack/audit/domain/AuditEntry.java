package com.yahyaelomari.healthpack.audit.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.domain.Persistable;

/**
 * One fact in the audit log. It has no methods that change it, and the database refuses changes too.
 *
 * <p>The columns next to {@code event} repeat parts of it, so that they can be searched.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "audit_entry")
public class AuditEntry implements Persistable<Long> {

    /** 1 for the first entry, then without gaps. */
    @Id
    @Column(name = "position", nullable = false, updatable = false)
    private Long position;

    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;

    @Column(name = "source", nullable = false, updatable = false)
    private String source;

    @Column(name = "type", nullable = false, updatable = false)
    private String type;

    @Column(name = "subject", nullable = false, updatable = false)
    private UUID subject;

    @Column(name = "patient_id", updatable = false)
    private UUID patientId;

    /** The login behind the request. Null when a scheduled job did it. */
    @Column(name = "actor", updatable = false)
    private String actor;

    @Column(name = "correlation_id", updatable = false)
    private String correlationId;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    /** The fact exactly as it was read. */
    @Column(name = "event", nullable = false, updatable = false)
    private String event;

    @Column(name = "previous_hash", nullable = false, updatable = false, length = 64)
    private String previousHash;

    @Column(name = "hash", nullable = false, updatable = false, length = 64)
    private String hash;

    /** The ID is known before the entry is saved, so JPA can't tell from it whether the entry is new. */
    @Transient
    @Getter(AccessLevel.NONE)
    private boolean saved;

    private AuditEntry(long previousPosition, String previousHash, Fact fact, Instant recordedAt, ChainHash chain) {
        this.position = previousPosition + 1;
        this.eventId = fact.id();
        this.source = fact.source();
        this.type = fact.type();
        this.subject = fact.subject();
        this.patientId = fact.patientId();
        this.actor = fact.actor();
        this.correlationId = fact.correlationId();
        this.occurredAt = fact.occurredAt().truncatedTo(ChronoUnit.MICROS); // as PostgreSQL keeps it
        this.recordedAt = recordedAt;
        this.event = fact.text();
        this.previousHash = previousHash;
        this.hash = chain.next(previousHash, position, recordedAt, event);
    }

    /** The entry that comes after the one with this position and hash. */
    public static AuditEntry following(
            long previousPosition, String previousHash, Fact fact, Instant recordedAt, ChainHash chain) {
        return new AuditEntry(previousPosition, previousHash, fact, recordedAt, chain);
    }

    /** Compares every column. */
    public boolean saysTheSameAs(AuditEntry other) {
        return allColumns().equals(other.allColumns());
    }

    private List<Object> allColumns() {
        return Arrays.asList(
                position,
                eventId,
                source,
                type,
                subject,
                patientId,
                actor,
                correlationId,
                occurredAt,
                recordedAt,
                event,
                previousHash,
                hash);
    }

    @Override
    public Long getId() {
        return position;
    }

    @Override
    public boolean isNew() {
        return !saved;
    }

    @PostLoad
    @PostPersist
    void isSaved() {
        saved = true;
    }
}
