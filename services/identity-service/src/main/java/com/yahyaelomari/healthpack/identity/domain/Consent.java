package com.yahyaelomari.healthpack.identity.domain;

import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * One time that a patient allowed something, until they took it back. Allowing it again is a new consent. New ones are
 * made by {@code ConsentRepository.allow}, which can't lose a race.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "consent")
public class Consent {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, updatable = false)
    private ConsentScope scope;

    @Column(name = "granted_at", nullable = false, updatable = false)
    private Instant grantedAt;

    /** Null while the patient still allows it. */
    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    public boolean isOpen() {
        return withdrawnAt == null;
    }

    /** Only once: when it ended is history, and history doesn't change. */
    public void withdraw(Instant now) {
        if (!isOpen()) {
            throw new StatusConflictException("Consent " + id + " is already withdrawn");
        }
        // The clocks of two copies of this service can differ a little, and that must not stop anyone from withdrawing
        withdrawnAt = now.isBefore(grantedAt) ? grantedAt : now;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof Consent consent && id != null && id.equals(consent.id));
    }

    @Override
    public int hashCode() {
        return Consent.class.hashCode();
    }

    @Override
    public String toString() {
        return "Consent{id=" + id + ", scope=" + scope + ", open=" + isOpen() + "}";
    }
}
