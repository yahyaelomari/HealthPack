package com.yahyaelomari.healthpack.pharmacy.service;

import com.yahyaelomari.healthpack.common.error.ImpossibleValueException;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import com.yahyaelomari.healthpack.pharmacy.api.dto.DispenseRequest;
import com.yahyaelomari.healthpack.pharmacy.api.dto.DispenseResponse;
import com.yahyaelomari.healthpack.pharmacy.domain.Dispense;
import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import com.yahyaelomari.healthpack.pharmacy.event.PrescriptionFacts;
import com.yahyaelomari.healthpack.pharmacy.exception.PrescriptionNotFoundException;
import com.yahyaelomari.healthpack.pharmacy.mapper.PrescriptionMapper;
import com.yahyaelomari.healthpack.pharmacy.repository.DispenseRepository;
import com.yahyaelomari.healthpack.pharmacy.repository.PrescriptionRepository;
import jakarta.annotation.Nullable;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

@Service
@Transactional
@RequiredArgsConstructor
public class DispenseService {

    private final PrescriptionRepository prescriptions;
    private final DispenseRepository dispenses;
    private final PrescriptionMapper mapper;
    private final PrescriptionFacts facts;
    private final TransactionOperations transaction;
    private final Clock clock;

    /**
     * Hands a prescription out once, however often the same request arrives.
     *
     * @param idempotencyKey the same for every try of one request
     * @throws StatusConflictException when it can't be handed out, or changed since the caller looked at it
     * @throws OptimisticLockingFailureException when someone else changed the prescription in the same moment
     */
    // The transaction is inside, because after a lost race there is one more look at what the winner saved
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public DispenseResponse dispense(UUID id, UUID idempotencyKey, DispenseRequest request) {
        try {
            return transaction.execute(status -> handOut(id, idempotencyKey, request));
        } catch (OptimisticLockingFailureException e) {
            // A double click loses against itself. Anyone else has to look at the prescription again
            return earlierResult(id, idempotencyKey, request.quantity()).orElseThrow(() -> e);
        }
    }

    /** The first time first. */
    @Transactional(readOnly = true)
    public List<DispenseResponse> of(UUID prescriptionId) {
        return dispenses.findByPrescriptionIdOrderByNumber(prescriptionId).stream()
                .map(mapper::toResponse)
                .toList();
    }

    private DispenseResponse handOut(UUID id, UUID idempotencyKey, DispenseRequest request) {
        Prescription prescription = prescriptions.findById(id).orElseThrow(() -> new PrescriptionNotFoundException(id));
        // After the prescription, not before it: then the first try is either found here, or it made the version of
        // the prescription out of date, and the save below fails
        Optional<DispenseResponse> earlier = earlierResult(id, idempotencyKey, request.quantity());
        if (earlier.isPresent()) {
            return earlier.get();
        }
        // Only now, because for a repeated request the version has moved on
        if (request.version() != prescription.getVersion()) {
            throw new StatusConflictException("Prescription " + id
                    + " has changed since it was opened. Nothing was handed out, look at it again first");
        }
        Integer wanted = request.quantity();
        int quantity = wanted == null ? prescription.getQuantity() : wanted;
        if (quantity > prescription.getQuantity()) {
            throw new ImpossibleValueException("Not more than the prescribed quantity can be handed out");
        }
        // PostgreSQL keeps microseconds, so the answer now and the answer later are the same
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        // Whoever fetches a renewal early uses up what is left of the old prescription first
        Instant start = prescriptions
                .findEndOfSupply(prescription.getPatientId(), prescription.getCode())
                .filter(now::isBefore)
                .orElse(now);
        int number = prescription.dispense(start);
        Prescription changed = prescriptions.saveAndFlush(prescription);
        Dispense dispense = dispenses.saveAndFlush(Dispense.builder()
                .prescriptionId(id)
                .number(number)
                .quantity(quantity)
                .idempotencyKey(idempotencyKey)
                .dispensedAt(now)
                .build());
        facts.dispensed(changed);
        return mapper.toResponse(dispense);
    }

    private Optional<DispenseResponse> earlierResult(UUID id, UUID idempotencyKey, @Nullable Integer quantity) {
        return dispenses
                .findByPrescriptionIdAndIdempotencyKey(id, idempotencyKey)
                .map(earlier -> {
                    // Not a repeat, but a new request with an old key. The old answer would hide that nothing happened
                    if (quantity != null && quantity != earlier.getQuantity()) {
                        throw new ImpossibleValueException(
                                "This Idempotency-Key was already used to hand out another quantity");
                    }
                    return mapper.toResponse(earlier);
                });
    }
}
