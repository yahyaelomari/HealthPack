package com.yahyaelomari.healthpack.identity.service;

import com.yahyaelomari.healthpack.identity.api.dto.ConsentResponse;
import com.yahyaelomari.healthpack.identity.api.dto.ConsentStateResponse;
import com.yahyaelomari.healthpack.identity.domain.Consent;
import com.yahyaelomari.healthpack.identity.domain.ConsentScope;
import com.yahyaelomari.healthpack.identity.event.ConsentFacts;
import com.yahyaelomari.healthpack.identity.mapper.ConsentMapper;
import com.yahyaelomari.healthpack.identity.repository.ConsentRepository;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What patients allow. Repeating a change is harmless: it saves nothing and publishes nothing. */
@Service
@Transactional
@RequiredArgsConstructor
public class ConsentService {

    private final ConsentRepository consents;
    private final ConsentMapper mapper;
    private final ConsentFacts facts;
    private final Clock clock;

    /** Every scope there is, so that the web app can offer those the patient never decided about. */
    @Transactional(readOnly = true)
    public List<ConsentStateResponse> statesOf(UUID patientId) {
        return Arrays.stream(ConsentScope.values())
                .map(scope -> consents.findLatest(patientId, scope)
                        .map(ConsentStateResponse::of)
                        .orElseGet(() -> ConsentStateResponse.neverGranted(scope)))
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<ConsentResponse> historyOf(UUID patientId, Pageable pageable) {
        return consents.findByPatientId(patientId, pageable).map(mapper::toResponse);
    }

    /** Never put a cache in front of it: a consent that was just withdrawn must not count any more. */
    @Transactional(readOnly = true)
    public boolean isGranted(UUID patientId, ConsentScope scope) {
        return consents.existsByPatientIdAndScopeAndWithdrawnAtIsNull(patientId, scope);
    }

    public ConsentStateResponse grant(UUID patientId, ConsentScope scope) {
        boolean isNew = consents.allow(UUID.randomUUID(), patientId, scope.name(), clock.instant()) == 1;
        Consent latest = consents.findLatest(patientId, scope).orElseThrow();
        if (isNew) {
            facts.granted(latest);
        }
        return ConsentStateResponse.of(latest);
    }

    public void withdraw(UUID patientId, ConsentScope scope) {
        // The second of two at the same moment waits for the first, and then finds nothing open any more
        consents.findAndHoldByPatientIdAndScopeAndWithdrawnAtIsNull(patientId, scope)
                .ifPresent(consent -> {
                    consent.withdraw(clock.instant());
                    facts.withdrawn(consent);
                });
    }
}
