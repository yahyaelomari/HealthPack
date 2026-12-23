package com.yahyaelomari.healthpack.audit.repository;

import com.yahyaelomari.healthpack.audit.api.dto.AuditCriteria;
import com.yahyaelomari.healthpack.audit.domain.AuditEntry;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.jpa.domain.Specification;

public final class AuditSpecifications {

    private AuditSpecifications() {}

    /** Entries that fit every criterion that is given. */
    public static Specification<AuditEntry> fitting(AuditCriteria criteria) {
        return (entry, query, builder) -> {
            List<Predicate> all = new ArrayList<>();
            if (criteria.patientId() != null) {
                all.add(builder.equal(entry.get("patientId"), criteria.patientId()));
            }
            if (criteria.actor() != null) {
                all.add(builder.equal(entry.get("actor"), criteria.actor()));
            }
            if (criteria.type() != null) {
                all.add(builder.equal(entry.get("type"), criteria.type()));
            }
            if (criteria.from() != null) {
                all.add(builder.greaterThanOrEqualTo(entry.get("occurredAt"), criteria.from()));
            }
            if (criteria.until() != null) {
                all.add(builder.lessThan(entry.get("occurredAt"), criteria.until()));
            }
            return builder.and(all.toArray(Predicate[]::new));
        };
    }
}
