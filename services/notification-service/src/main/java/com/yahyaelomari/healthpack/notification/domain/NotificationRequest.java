package com.yahyaelomari.healthpack.notification.domain;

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

/** One message somebody should get. It holds who and what, never an address. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "notification_request")
public class NotificationRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "dedupe_key", nullable = false, updatable = false, length = 200)
    private String dedupeKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "recipient_type", nullable = false, updatable = false, length = 16)
    private RecipientType recipientType;

    @Column(name = "recipient_id", nullable = false, updatable = false)
    private UUID recipientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "template", nullable = false, updatable = false, length = 50)
    private NotificationTemplate template;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, updatable = false, length = 16)
    private Priority priority;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "variables", nullable = false, updatable = false)
    private Map<String, String> variables;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private NotificationStatus status;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "expires_at", updatable = false)
    private Instant expiresAt;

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
    public NotificationRequest(
            String dedupeKey,
            RecipientType recipientType,
            UUID recipientId,
            NotificationTemplate template,
            Priority priority,
            Map<String, String> variables,
            Instant acceptedAt,
            Instant expiresAt,
            String correlationId) {
        this.dedupeKey = Objects.requireNonNull(dedupeKey, "dedupeKey is required");
        this.recipientType = Objects.requireNonNull(recipientType, "recipientType is required");
        this.recipientId = Objects.requireNonNull(recipientId, "recipientId is required");
        this.template = Objects.requireNonNull(template, "template is required");
        this.priority = Objects.requireNonNull(priority, "priority is required");
        this.variables = variables == null ? Map.of() : Map.copyOf(variables);
        this.nextAttemptAt = Objects.requireNonNull(acceptedAt, "acceptedAt is required");
        this.expiresAt = expiresAt;
        this.correlationId = correlationId;
        this.status = NotificationStatus.PENDING;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof NotificationRequest other && id != null && id.equals(other.id));
    }

    @Override
    public int hashCode() {
        return NotificationRequest.class.hashCode();
    }

    @Override
    public String toString() {
        return "NotificationRequest{id=" + id + ", template=" + template + ", status=" + status + "}";
    }
}
