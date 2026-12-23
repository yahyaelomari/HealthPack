package com.yahyaelomari.healthpack.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** One try to send a {@link NotificationRequest}. Never changed afterwards. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "delivery_attempt")
public class DeliveryAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "request_id", nullable = false, updatable = false)
    private UUID requestId;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, updatable = false, length = 16)
    private Channel channel;

    @Column(name = "successful", nullable = false, updatable = false)
    private boolean successful;

    /** The kind of failure, or null. Never its text, which can hold the address. */
    @Column(name = "problem", updatable = false, length = 100)
    private String problem;

    @Column(name = "attempted_at", nullable = false, updatable = false)
    private Instant attemptedAt;

    private DeliveryAttempt(UUID requestId, Channel channel, String problem, Instant attemptedAt) {
        this.requestId = Objects.requireNonNull(requestId, "requestId is required");
        this.channel = Objects.requireNonNull(channel, "channel is required");
        this.successful = problem == null;
        this.problem = problem;
        this.attemptedAt = Objects.requireNonNull(attemptedAt, "attemptedAt is required");
    }

    public static DeliveryAttempt succeeded(UUID requestId, Channel channel, Instant at) {
        return new DeliveryAttempt(requestId, channel, null, at);
    }

    public static DeliveryAttempt failed(UUID requestId, Channel channel, String problem, Instant at) {
        return new DeliveryAttempt(requestId, channel, Objects.requireNonNull(problem, "problem is required"), at);
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof DeliveryAttempt other && id != null && id.equals(other.id));
    }

    @Override
    public int hashCode() {
        return DeliveryAttempt.class.hashCode();
    }

    @Override
    public String toString() {
        return "DeliveryAttempt{requestId=" + requestId + ", channel=" + channel + ", problem=" + problem + "}";
    }
}
