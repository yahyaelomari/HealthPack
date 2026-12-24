package com.yahyaelomari.healthpack.pharmacy.service;

import com.yahyaelomari.healthpack.common.encounter.VisitLookup;
import com.yahyaelomari.healthpack.common.error.ImpossibleValueException;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.pharmacy.api.dto.InteractionResponse;
import com.yahyaelomari.healthpack.pharmacy.api.dto.InteractionResponse.InteractingDrug;
import com.yahyaelomari.healthpack.pharmacy.api.dto.IssuePrescriptionRequest;
import com.yahyaelomari.healthpack.pharmacy.api.dto.IssuedPrescriptionResponse;
import com.yahyaelomari.healthpack.pharmacy.api.dto.PrescriptionResponse;
import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import com.yahyaelomari.healthpack.pharmacy.domain.PrescriptionStatus;
import com.yahyaelomari.healthpack.pharmacy.domain.Severity;
import com.yahyaelomari.healthpack.pharmacy.event.PrescriptionFacts;
import com.yahyaelomari.healthpack.pharmacy.event.PrescriptionPdf;
import com.yahyaelomari.healthpack.pharmacy.exception.AlreadyPrescribedException;
import com.yahyaelomari.healthpack.pharmacy.exception.ContraindicatedException;
import com.yahyaelomari.healthpack.pharmacy.exception.PrescriptionNotFoundException;
import com.yahyaelomari.healthpack.pharmacy.grpc.InteractionClient;
import com.yahyaelomari.healthpack.pharmacy.mapper.PrescriptionMapper;
import com.yahyaelomari.healthpack.pharmacy.repository.PatientLock;
import com.yahyaelomari.healthpack.pharmacy.repository.PrescriptionRepository;
import com.yahyaelomari.healthpack.pharmacy.repository.TakenDrug;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import jakarta.annotation.Nullable;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

@Service
@Transactional
@RequiredArgsConstructor
public class PrescriptionService {

    /** How often a drug is checked again because another one was prescribed to the patient meanwhile. */
    private static final int MOST_CHECKS = 3;

    // Not overrideReason: sorted by it, a patient's own list would show which prescriptions have one
    private static final Set<String> SORT_FIELDS = Set.of("id", "issuedAt", "display", "status");

    private final PrescriptionRepository prescriptions;
    private final PatientLock patientLock;
    private final PrescriptionMapper mapper;
    private final VisitLookup visits;
    private final CodeLookup codes;
    private final InteractionClient interactions;
    private final PrescriptionFacts facts;
    private final PrescriptionPdf pdf;
    private final TransactionOperations transaction;
    private final Clock clock;

    /**
     * The check takes up to seconds, so it can't happen under a lock. Instead, whoever saves looks again: if the
     * patient's drugs aren't those that were checked any more, the check starts over.
     */
    // No transaction here: the gRPC calls must not hold a database connection. Only the save has one.
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public IssuedPrescriptionResponse issue(IssuePrescriptionRequest request) {
        EncounterSummary visit = visits.requireOpen(request.encounterId());
        CodedConcept drug = codes.require(ConceptCategory.DRUG, request.code());
        UUID patientId = UUID.fromString(visit.getPatientId());
        for (int check = 0; check < MOST_CHECKS; check++) {
            Set<TakenDrug> taken = drugsTakenBy(patientId);
            List<InteractionResponse> found = interactionsOf(drug, taken);
            Prescription prescription = Prescription.builder()
                    .encounterId(request.encounterId())
                    .patientId(patientId)
                    .practitionerId(UUID.fromString(visit.getPractitionerId()))
                    .code(drug.code())
                    .display(drug.display())
                    .dosage(request.dosage())
                    .quantity(request.quantity())
                    .daysSupply(request.daysSupply())
                    .refills(request.refills())
                    // PostgreSQL keeps microseconds, so the answer now and the answer later are the same
                    .issuedAt(clock.instant().truncatedTo(ChronoUnit.MICROS))
                    .overrideReason(reasonToKeep(found, request))
                    .build();
            Optional<IssuedPrescriptionResponse> issued =
                    transaction.execute(status -> saveIfStill(taken, prescription, found));
            if (issued.isPresent()) {
                return issued.get();
            }
        }
        throw new StatusConflictException("Other prescriptions for this patient are being written, try again");
    }

    @Transactional(readOnly = true)
    public PrescriptionResponse findById(UUID id) {
        return mapper.toResponse(getOrThrow(id));
    }

    /** @param statuses which ones, or nothing for all */
    @Transactional(readOnly = true)
    public Page<PrescriptionResponse> ofPatient(UUID patientId, Set<PrescriptionStatus> statuses, Pageable pageable) {
        if (pageable.getSort().stream().anyMatch(order -> !SORT_FIELDS.contains(order.getProperty()))) {
            throw new ImpossibleValueException("Unknown sort field");
        }
        Set<PrescriptionStatus> wanted = statuses.isEmpty() ? EnumSet.allOf(PrescriptionStatus.class) : statuses;
        return prescriptions
                .findByPatientIdAndStatusIn(patientId, wanted, pageable)
                .map(mapper::toResponse);
    }

    public PrescriptionResponse cancel(UUID id, String reason) {
        Prescription prescription = getOrThrow(id);
        prescription.cancel(reason);
        Prescription cancelled = prescriptions.saveAndFlush(prescription);
        facts.cancelled(cancelled);
        return mapper.toResponse(cancelled);
    }

    /** @return nothing when the patient's drugs aren't those that were checked any more */
    private Optional<IssuedPrescriptionResponse> saveIfStill(
            Set<TakenDrug> checked, Prescription prescription, List<InteractionResponse> warnings) {
        // Two practitioners who prescribe at the same moment get here one after the other, so the second one sees
        // what the first one saved. Only a new prescription needs the lock, because nothing else adds a drug. Handing
        // out keeps it among those that are taken, and a drug that is cancelled or used up makes nothing dangerous
        patientLock.hold(prescription.getPatientId());
        if (!drugsTakenBy(prescription.getPatientId()).equals(checked)) {
            return Optional.empty();
        }
        Prescription issued = prescriptions.saveAndFlush(prescription);
        facts.issued(issued);
        pdf.request(issued);
        return Optional.of(mapper.toIssued(issued, warnings));
    }

    private Set<TakenDrug> drugsTakenBy(UUID patientId) {
        return prescriptions.findDrugsTakenBy(patientId, clock.instant());
    }

    private List<InteractionResponse> interactionsOf(CodedConcept drug, Set<TakenDrug> taken) {
        taken.stream()
                .filter(other -> other.status() == PrescriptionStatus.ACTIVE)
                .filter(other -> other.code().equals(drug.code()))
                .findFirst()
                .ifPresent(same -> {
                    throw new AlreadyPrescribedException(same.id());
                });
        // Without the new drug: when its old supply isn't used up yet, this is a renewal. Another drug is there twice
        // after its own renewal, and counts once
        Map<String, String> others = taken.stream()
                .filter(other -> !other.code().equals(drug.code()))
                .collect(Collectors.toMap(TakenDrug::code, TakenDrug::display, (one, again) -> one));
        return interactions.find(drug.code(), others.keySet()).stream()
                .map(found -> new InteractionResponse(
                        found.severity(),
                        found.effect(),
                        new InteractingDrug(drug.code(), drug.display(), found.ingredient()),
                        new InteractingDrug(found.otherCode(), others.get(found.otherCode()), found.otherIngredient())))
                .toList();
    }

    /**
     * Without a contraindication a reason would only make the pharmacist look for one, so it isn't kept. One that is
     * about another drug doesn't count: whoever wrote it didn't know of this one.
     */
    @Nullable
    private static String reasonToKeep(List<InteractionResponse> found, IssuePrescriptionRequest request) {
        Set<String> dangerous = found.stream()
                .filter(interaction -> interaction.severity() == Severity.CONTRAINDICATED)
                .map(interaction -> interaction.otherDrug().code())
                .collect(Collectors.toSet());
        if (dangerous.isEmpty()) {
            return null;
        }
        String reason = request.overrideReason();
        Set<String> known = request.overrideDrugs();
        if (reason == null || reason.isBlank() || known == null || !known.containsAll(dangerous)) {
            throw new ContraindicatedException(found);
        }
        return reason;
    }

    private Prescription getOrThrow(UUID id) {
        return prescriptions.findById(id).orElseThrow(() -> new PrescriptionNotFoundException(id));
    }
}
