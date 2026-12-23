package com.yahyaelomari.healthpack.identity.domain;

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
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/**
 * Connects a Keycloak login to a patient or a practitioner. A link is never edited: a wrong one is
 * removed and made again, so nothing here can move a login from one patient to another by accident.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "user_link")
public class UserLink {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "subject", nullable = false, updatable = false, length = 64)
    private String subject;

    @Enumerated(EnumType.STRING)
    @Column(name = "link_type", nullable = false, updatable = false, length = 16)
    private LinkType type;

    @Column(name = "target_id", nullable = false, updatable = false)
    private UUID targetId;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Builder
    public UserLink(String subject, LinkType type, UUID targetId) {
        if (subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("subject is required");
        }
        this.subject = subject;
        this.type = Objects.requireNonNull(type, "type is required");
        this.targetId = Objects.requireNonNull(targetId, "targetId is required");
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof UserLink other && id != null && id.equals(other.id));
    }

    @Override
    public int hashCode() {
        return UserLink.class.hashCode();
    }

    @Override
    public String toString() {
        return "UserLink{id=" + id + ", type=" + type + ", targetId=" + targetId + "}";
    }
}
