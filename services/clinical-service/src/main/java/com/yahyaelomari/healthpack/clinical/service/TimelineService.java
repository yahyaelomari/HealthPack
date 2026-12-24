package com.yahyaelomari.healthpack.clinical.service;

import com.yahyaelomari.healthpack.clinical.api.dto.TimelineEntryResponse;
import com.yahyaelomari.healthpack.clinical.domain.TimelineKind;
import com.yahyaelomari.healthpack.clinical.repository.TimelineRepository;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TimelineService {

    private final TimelineRepository timeline;

    /** @param kinds what to show, or nothing for everything */
    public Page<TimelineEntryResponse> ofPatient(UUID patientId, Set<TimelineKind> kinds, Pageable pageable) {
        Set<TimelineKind> wanted = kinds.isEmpty() ? EnumSet.allOf(TimelineKind.class) : kinds;
        return timeline.findByPatientIdAndKindIn(patientId, wanted, pageable).map(TimelineEntryResponse::of);
    }
}
