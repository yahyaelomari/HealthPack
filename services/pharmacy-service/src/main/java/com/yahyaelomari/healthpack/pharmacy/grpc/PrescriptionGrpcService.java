package com.yahyaelomari.healthpack.pharmacy.grpc;

import com.google.protobuf.Timestamp;
import com.yahyaelomari.healthpack.common.grpc.RequestedIds;
import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import com.yahyaelomari.healthpack.pharmacy.repository.PrescriptionRepository;
import com.yahyaelomari.healthpack.proto.prescription.BatchGetCurrentPrescriptionsRequest;
import com.yahyaelomari.healthpack.proto.prescription.BatchGetCurrentPrescriptionsResponse;
import com.yahyaelomari.healthpack.proto.prescription.PatientPrescriptions;
import com.yahyaelomari.healthpack.proto.prescription.PrescriptionLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.prescription.PrescriptionSummary;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.SequencedSet;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.grpc.server.service.GrpcService;

/**
 * Tells other services what patients take, as prescription.proto describes. Only a HealthPack service gets in:
 * ServiceTokenServerAutoConfiguration in healthpack-common refuses every call without a service token.
 */
@GrpcService
@RequiredArgsConstructor
public class PrescriptionGrpcService extends PrescriptionLookupServiceGrpc.PrescriptionLookupServiceImplBase {

    private static final int MOST_IDS = 100;

    private final PrescriptionRepository prescriptions;
    private final Clock clock;

    @Override
    public void batchGetCurrentPrescriptions(
            BatchGetCurrentPrescriptionsRequest request, StreamObserver<BatchGetCurrentPrescriptionsResponse> answer) {
        SequencedSet<UUID> patients;
        try {
            patients = RequestedIds.read(request.getPatientIdsList(), MOST_IDS);
        } catch (StatusRuntimeException e) {
            answer.onError(e);
            return;
        }
        Map<UUID, List<Prescription>> found = prescriptions.findCurrent(patients, clock.instant()).stream()
                .collect(Collectors.groupingBy(Prescription::getPatientId));

        BatchGetCurrentPrescriptionsResponse.Builder response = BatchGetCurrentPrescriptionsResponse.newBuilder();
        for (UUID patient : patients) {
            response.addPatients(PatientPrescriptions.newBuilder()
                    .setPatientId(patient.toString())
                    .addAllPrescriptions(found.getOrDefault(patient, List.of()).stream()
                            .map(PrescriptionGrpcService::summaryOf)
                            .toList()));
        }
        answer.onNext(response.build());
        answer.onCompleted();
    }

    // Not the reason for an override: that is a note between professionals, and this answer is for patients too
    private static PrescriptionSummary summaryOf(Prescription prescription) {
        PrescriptionSummary.Builder summary = PrescriptionSummary.newBuilder()
                .setId(prescription.getId().toString())
                .setPractitionerId(prescription.getPractitionerId().toString())
                .setCode(prescription.getCode())
                .setDisplay(prescription.getDisplay())
                .setDosage(prescription.getDosage())
                .setRefillsLeft(prescription.getRefillsLeft())
                .setIssuedAt(timestamp(prescription.getIssuedAt()));
        if (prescription.getSupplyUntil() != null) {
            summary.setSupplyUntil(timestamp(prescription.getSupplyUntil()));
        }
        return summary.build();
    }

    static Timestamp timestamp(Instant time) {
        return Timestamp.newBuilder()
                .setSeconds(time.getEpochSecond())
                .setNanos(time.getNano())
                .build();
    }
}
