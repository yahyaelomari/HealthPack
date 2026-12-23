package com.yahyaelomari.healthpack.audit.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** The end of the chain, where the next entry goes. There is one row, and the first migration made it. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "audit_head")
public class AuditHead {

    /** What the first entry has as the hash of the one before it. */
    public static final String START = "0".repeat(64);

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private short id;

    @Column(name = "position", nullable = false)
    private long position;

    @Column(name = "hash", nullable = false, length = 64)
    private String hash;

    public void moveTo(AuditEntry entry) {
        this.position = entry.getPosition();
        this.hash = entry.getHash();
    }
}
