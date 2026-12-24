package com.yahyaelomari.healthpack.billing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/** One thing on an invoice. Its text and price are copies, so a new price list changes no invoice. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "invoice_line")
public class InvoiceLine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Getter(AccessLevel.NONE)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private Invoice invoice;

    @Column(name = "code", nullable = false, updatable = false)
    private String code;

    @Column(name = "description", nullable = false, updatable = false)
    private String description;

    @Getter(AccessLevel.NONE)
    @Column(name = "unit_amount", nullable = false, updatable = false)
    private long unitAmount;

    @Column(name = "quantity", nullable = false, updatable = false)
    private int quantity;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Only {@link Invoice#addLine} makes one, because it checks the currency. */
    InvoiceLine(Invoice invoice, Price price, int quantity) {
        this.invoice = invoice;
        this.code = price.getCode();
        this.description = price.getDescription();
        this.unitAmount = price.getUnitPrice().cents();
        this.quantity = quantity;
    }

    public Money getUnitPrice() {
        return new Money(unitAmount, invoice.getCurrency());
    }

    public Money getTotal() {
        return getUnitPrice().times(quantity);
    }
}
