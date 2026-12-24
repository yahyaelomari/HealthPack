package com.yahyaelomari.healthpack.audit.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** What a check of the whole chain found. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "chain_verification")
public class ChainVerification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "checked_at", nullable = false, updatable = false)
    private Instant checkedAt;

    /** How many entries were right, from the first. */
    @Column(name = "entries", nullable = false, updatable = false)
    private long entries;

    @Column(name = "last_hash", nullable = false, updatable = false, length = 64)
    private String lastHash;

    /** The first entry that is wrong or missing. Null when the chain is intact. */
    @Column(name = "broken_at", updatable = false)
    private Long brokenAt;

    @Column(name = "problem", updatable = false)
    private String problem;

    private ChainVerification(Instant checkedAt, long entries, String lastHash, Long brokenAt, String problem) {
        this.checkedAt = checkedAt;
        this.entries = entries;
        this.lastHash = lastHash;
        this.brokenAt = brokenAt;
        this.problem = problem;
    }

    public static ChainVerification intact(Instant checkedAt, long entries, String lastHash) {
        return new ChainVerification(checkedAt, entries, lastHash, null, null);
    }

    public static ChainVerification broken(Instant checkedAt, long entries, String lastHash, String problem) {
        return new ChainVerification(checkedAt, entries, lastHash, entries + 1, problem);
    }

    public boolean isIntact() {
        return brokenAt == null;
    }

    /** Whether this is the last entry of this check, but with another hash. */
    public boolean contradicts(AuditEntry entry) {
        return entry.getPosition() == entries && !ChainHash.same(entry.getHash(), lastHash);
    }
}
