package com.yahyaelomari.healthpack.billing.domain;

import com.yahyaelomari.healthpack.common.error.ImpossibleValueException;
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

/** A request to an insurer to pay an invoice, or a part of it. Whoever changes it holds the invoice's row. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "claim")
public class Claim {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private ClaimStatus status;

    @Column(name = "insurer", nullable = false, updatable = false)
    private String insurer;

    /** Personal: never in a log, and never in a fact. */
    @Column(name = "member_number", nullable = false, updatable = false)
    private String memberNumber;

    /** What the insurer said it pays, in cents. Null unless it accepted. */
    @Column(name = "covered_amount")
    private Long coveredCents;

    @Column(name = "reason")
    private String reason;

    @Column(name = "submitted_at", nullable = false, updatable = false)
    private Instant submittedAt;

    @Column(name = "answered_at")
    private Instant answeredAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Builder
    public Claim(UUID invoiceId, String insurer, String memberNumber, Instant submittedAt) {
        this.invoiceId = invoiceId;
        this.insurer = insurer;
        this.memberNumber = memberNumber;
        this.submittedAt = submittedAt;
        this.status = ClaimStatus.OPEN;
    }

    /** @param coveredCents what the insurer pays. It belongs to an accepted claim, and only to that */
    public void answer(ClaimDecision decision, Long coveredCents, String reason, Instant now) {
        if (status != ClaimStatus.OPEN) {
            throw new StatusConflictException("Claim " + id + " is " + status + ", so it has its answer already");
        }
        if ((decision == ClaimDecision.ACCEPTED) != (coveredCents != null)) {
            throw new ImpossibleValueException(
                    "An accepted claim needs coveredCents, and a denied one must not have it");
        }
        this.status = decision == ClaimDecision.ACCEPTED ? ClaimStatus.ACCEPTED : ClaimStatus.DENIED;
        this.coveredCents = coveredCents;
        this.reason = reason;
        this.answeredAt = now;
    }
}
