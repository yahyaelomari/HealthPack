package com.yahyaelomari.healthpack.clinical.repository;

import com.yahyaelomari.healthpack.clinical.domain.TimelineEntry;
import com.yahyaelomari.healthpack.clinical.domain.TimelineKind;
import java.util.Collection;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/** Only reads: the timeline is a view. */
public interface TimelineRepository extends Repository<TimelineEntry, UUID> {

    Page<TimelineEntry> findByPatientIdAndKindIn(UUID patientId, Collection<TimelineKind> kinds, Pageable pageable);
}
