package com.yahyaelomari.healthpack.billing.domain;

import com.yahyaelomari.healthpack.billing.exception.InvoiceLineNotFoundException;
import com.yahyaelomari.healthpack.common.error.ImpossibleValueException;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** What a patient has to pay for one visit. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "invoice")
public class Invoice {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "encounter_id", nullable = false, updatable = false)
    private UUID encounterId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private InvoiceStatus status;

    /** Of all its lines. */
    @Column(name = "currency", nullable = false, updatable = false)
    private String currency;

    // A page of invoices needs the totals, so the lines of all of them come with one query
    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt, id")
    @BatchSize(size = 100)
    private List<InvoiceLine> lines = new ArrayList<>();

    /** Null until it is issued, and so are the two dates. */
    @Column(name = "number")
    private String number;

    @Column(name = "issued_on")
    private LocalDate issuedOn;

    @Column(name = "due_on")
    private LocalDate dueOn;

    @Column(name = "void_reason")
    private String voidReason;

    /** What insurers pay of it, in cents. Never more than the total. */
    @Getter(AccessLevel.NONE)
    @Column(name = "covered_amount", nullable = false)
    private long coveredCents;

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
    public Invoice(UUID encounterId, UUID patientId, String currency) {
        this.encounterId = encounterId;
        this.patientId = patientId;
        this.currency = currency;
        this.status = InvoiceStatus.DRAFT;
    }

    /** Computed here and nowhere else. It isn't stored, so it can't differ from the lines. */
    public Money getTotal() {
        return lines.stream().map(InvoiceLine::getTotal).reduce(new Money(0, currency), Money::plus);
    }

    /** What insurers pay of it. */
    public Money getCovered() {
        return new Money(coveredCents, currency);
    }

    /** What the patient still has to pay. Nothing, once it is paid or void. */
    public Money getAmountDue() {
        boolean closed = status == InvoiceStatus.PAID || status == InvoiceStatus.VOID;
        return new Money(closed ? 0 : getTotal().cents() - coveredCents, currency);
    }

    public List<InvoiceLine> getLines() {
        return Collections.unmodifiableList(lines);
    }

    /** Copies the text and the price, as they are today. */
    public void addLine(Price price, int quantity) {
        requireDraft();
        String other = price.getUnitPrice().currency();
        if (!other.equals(currency)) {
            throw new ImpossibleValueException(
                    "The price " + price.getCode() + " is in " + other + ", and invoice " + id + " in " + currency);
        }
        lines.add(new InvoiceLine(this, price, quantity));
    }

    public void removeLine(UUID lineId) {
        requireDraft();
        if (!lines.removeIf(line -> line.getId().equals(lineId))) {
            throw new InvoiceLineNotFoundException(lineId);
        }
    }

    /** From now on the patient sees it, and it never changes again. */
    public void issue(String number, LocalDate issuedOn, LocalDate dueOn) {
        requireDraft();
        if (lines.isEmpty()) {
            throw new StatusConflictException("Invoice " + id + " has no lines, so there is nothing to pay");
        }
        this.status = InvoiceStatus.ISSUED;
        this.number = number;
        this.issuedOn = issuedOn;
        this.dueOn = dueOn;
    }

    /** Only then can money or an insurer's answer change something. */
    public void requireIssued() {
        if (status != InvoiceStatus.ISSUED) {
            throw new StatusConflictException("Invoice " + id + " is " + status + ", so there is nothing to pay");
        }
    }

    /**
     * An insurer pays a part of it, or all. The patient never owes less than nothing.
     *
     * @return whether nothing is left to pay, so that the invoice is paid
     */
    public boolean cover(long cents) {
        requireIssued();
        coveredCents += Math.min(cents, getAmountDue().cents());
        if (getAmountDue().cents() > 0) {
            return false;
        }
        markPaid();
        return true;
    }

    public void markPaid() {
        requireIssued();
        status = InvoiceStatus.PAID;
    }

    /** Nobody has to pay it. It keeps its number, because a missing one looks like a hidden invoice. */
    public void markVoid(String reason) {
        if (status != InvoiceStatus.DRAFT && status != InvoiceStatus.ISSUED) {
            throw new StatusConflictException("Invoice " + id + " is " + status + " and can't be made void");
        }
        status = InvoiceStatus.VOID;
        voidReason = reason;
    }

    private void requireDraft() {
        if (status != InvoiceStatus.DRAFT) {
            throw new StatusConflictException("Invoice " + id + " is " + status + ", only a draft can be changed");
        }
    }
}
