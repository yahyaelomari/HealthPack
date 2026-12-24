package com.yahyaelomari.healthpack.lab.service;

import com.yahyaelomari.healthpack.common.encounter.VisitLookup;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.lab.api.dto.LabOrderResponse;
import com.yahyaelomari.healthpack.lab.api.dto.LabResultResponse;
import com.yahyaelomari.healthpack.lab.api.dto.PlaceLabOrderRequest;
import com.yahyaelomari.healthpack.lab.api.dto.WaitingOrderResponse;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.LabResult;
import com.yahyaelomari.healthpack.lab.domain.OrderStatus;
import com.yahyaelomari.healthpack.lab.event.LabOrderFacts;
import com.yahyaelomari.healthpack.lab.exception.AlreadyOrderedException;
import com.yahyaelomari.healthpack.lab.exception.LabOrderNotFoundException;
import com.yahyaelomari.healthpack.lab.mapper.LabOrderMapper;
import com.yahyaelomari.healthpack.lab.repository.LabOrderRepository;
import com.yahyaelomari.healthpack.lab.repository.LabResultRepository;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

@Service
@Transactional
@RequiredArgsConstructor
public class LabOrderService {

    private static final Set<ConceptCategory> TESTS = EnumSet.of(ConceptCategory.PANEL, ConceptCategory.MEASUREMENT);

    private final LabOrderRepository orders;
    private final LabResultRepository results;
    private final LabOrderMapper mapper;
    private final VisitLookup visits;
    private final CodeLookup codes;
    private final LabOrderFacts facts;
    private final TransactionOperations transaction;
    private final Clock clock;

    // No transaction here: the two gRPC calls must not hold a database connection. Only the save has one.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public LabOrderResponse place(PlaceLabOrderRequest request) {
        EncounterSummary visit = visits.requireOpen(request.encounterId());
        CodedConcept test = codes.require(TESTS, request.code());
        LabOrder order = LabOrder.builder()
                .encounterId(request.encounterId())
                .patientId(UUID.fromString(visit.getPatientId()))
                .practitionerId(UUID.fromString(visit.getPractitionerId()))
                .code(test.code())
                .display(test.display())
                .priority(request.priority())
                // PostgreSQL keeps microseconds, so the answer now and the answer later are the same
                .orderedAt(clock.instant().truncatedTo(ChronoUnit.MICROS))
                .build();
        try {
            return transaction.execute(status -> {
                LabOrder placed = orders.saveAndFlush(order);
                facts.placed(placed);
                return mapper.toResponse(placed);
            });
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation
                    && "uq_lab_order_waiting".equals(violation.getConstraintName())) {
                throw new AlreadyOrderedException(request.code());
            }
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public LabOrderResponse findById(UUID id) {
        return mapper.toResponse(getOrThrow(id));
    }

    /** @param statuses which ones, or nothing for all */
    @Transactional(readOnly = true)
    public Page<LabOrderResponse> ofPatient(UUID patientId, Set<OrderStatus> statuses, Pageable pageable) {
        Set<OrderStatus> wanted = statuses.isEmpty() ? EnumSet.allOf(OrderStatus.class) : statuses;
        return orders.findByPatientIdAndStatusIn(patientId, wanted, pageable).map(mapper::toResponse);
    }

    public LabOrderResponse cancel(UUID id, String reason) {
        LabOrder order = getOrThrow(id);
        order.cancel(reason);
        LabOrder cancelled = orders.saveAndFlush(order);
        facts.cancelled(cancelled);
        return mapper.toResponse(cancelled);
    }

    @Transactional(readOnly = true)
    public Page<WaitingOrderResponse> waiting(Pageable pageable) {
        return orders.findWaiting(pageable).map(mapper::toWaiting);
    }

    /** Nothing while the order waits. */
    @Transactional(readOnly = true)
    public List<LabResultResponse> resultsOf(UUID id) {
        return results.findByLabOrderIdOrderByCode(id).stream()
                .map(mapper::toResponse)
                .toList();
    }

    /** @param code LOINC, or an empty text for every test */
    @Transactional(readOnly = true)
    public Page<LabResultResponse> resultsOfPatient(UUID patientId, String code, Pageable pageable) {
        Page<LabResult> found = code.isBlank()
                ? results.findByPatientId(patientId, pageable)
                : results.findByPatientIdAndCode(patientId, code, pageable);
        return found.map(mapper::toResponse);
    }

    private LabOrder getOrThrow(UUID id) {
        return orders.findById(id).orElseThrow(() -> new LabOrderNotFoundException(id));
    }
}
