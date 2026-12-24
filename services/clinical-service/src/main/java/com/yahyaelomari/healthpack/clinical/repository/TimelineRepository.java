package com.yahyaelomari.healthpack.clinical.repository;

import com.yahyaelomari.healthpack.clinical.domain.TimelineEntry;
import com.yahyaelomari.healthpack.clinical.domain.TimelineKind;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/** Only reads: the timeline is a view. */
public interface TimelineRepository extends Repository<TimelineEntry, UUID> {

    Page<TimelineEntry> findByPatientIdAndKindIn(UUID patientId, Collection<TimelineKind> kinds, Pageable pageable);

    /**
     * The latest entries of each patient, the newest first. One query for all of them. Every patient's visits are
     * found by the index on (patient_id, started_at), and the rest by the indexes on their encounter_id.
     */
    @Query(nativeQuery = true, value = """
            SELECT latest.*
            FROM unnest(CAST(:patientIds AS uuid[])) AS asked (patient_id)
            CROSS JOIN LATERAL (
                SELECT * FROM timeline_entry entry
                WHERE entry.patient_id = asked.patient_id
                ORDER BY entry.happened_at DESC, entry.id DESC
                LIMIT :limit) AS latest
            ORDER BY latest.happened_at DESC, latest.id DESC""")
    List<TimelineEntry> findLatest(UUID[] patientIds, int limit);
}
