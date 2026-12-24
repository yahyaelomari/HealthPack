package com.yahyaelomari.healthpack.billing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** What the clinic charges for one thing. The list comes from the migrations, and the service only reads it. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Immutable
@Table(name = "price")
public class Price {

    @Id
    @Column(name = "code", nullable = false)
    private String code;

    @Column(name = "description", nullable = false)
    private String description;

    @Getter(AccessLevel.NONE)
    @Column(name = "unit_amount", nullable = false)
    private long unitAmount;

    @Getter(AccessLevel.NONE)
    @Column(name = "currency", nullable = false)
    private String currency;

    /** A visit of this type is charged with it. Null for everything that is no visit. */
    @Enumerated(EnumType.STRING)
    @Column(name = "visit_type")
    private VisitType visitType;

    public Money getUnitPrice() {
        return new Money(unitAmount, currency);
    }
}
