package com.yahyaelomari.healthpack.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A browser in which a patient has allowed messages. Written by {@code PushSubscriptionRepository.put}. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "push_subscription")
public class PushSubscription {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "patient_id", nullable = false)
    private UUID patientId;

    @Column(name = "endpoint", nullable = false, updatable = false, length = 2000)
    private String endpoint;

    @Column(name = "p256dh", nullable = false, length = 100)
    private String p256dh;

    @Column(name = "auth", nullable = false, length = 50)
    private String auth;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof PushSubscription other && id != null && id.equals(other.id));
    }

    @Override
    public int hashCode() {
        return PushSubscription.class.hashCode();
    }

    @Override
    public String toString() {
        return "PushSubscription{id=" + id + "}"; // the endpoint is a secret: whoever has it can reach the browser
    }
}
