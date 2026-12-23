package com.yahyaelomari.healthpack.scheduling.repository;

import com.yahyaelomari.healthpack.scheduling.domain.AvailabilityRule;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AvailabilityRuleRepository extends JpaRepository<AvailabilityRule, UUID> {

    List<AvailabilityRule> findByPractitionerId(UUID practitionerId);

    // A query and not a derived delete: Hibernate would run that one after the new rows are
    // inserted, and the old hours would still be there to overlap with.
    @Modifying
    @Query("delete from AvailabilityRule rule where rule.practitionerId = :practitionerId")
    void deleteAllOf(UUID practitionerId);
}
