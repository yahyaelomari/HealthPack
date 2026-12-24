package com.yahyaelomari.healthpack.bff.grpc;

import com.yahyaelomari.healthpack.bff.api.dto.Prescription;
import com.yahyaelomari.healthpack.bff.exception.ServiceUnavailableException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.prescription.BatchGetCurrentPrescriptionsRequest;
import com.yahyaelomari.healthpack.proto.prescription.BatchGetCurrentPrescriptionsResponse;
import com.yahyaelomari.healthpack.proto.prescription.PrescriptionLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.prescription.PrescriptionSummary;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks pharmacy-service what patients take. */
@Component
public class PrescriptionClient {

    private final PrescriptionLookupServiceGrpc.PrescriptionLookupServiceBlockingStub stub;
    private final Duration deadline;

    public PrescriptionClient(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.pharmacy.deadline}") Duration deadline) {
        this.stub = PrescriptionLookupServiceGrpc.newBlockingStub(channels.createChannel("pharmacy"));
        this.deadline = deadline;
    }

    /** @return the current ones of each patient, the newest first */
    public Map<UUID, List<Prescription>> current(Collection<UUID> patientIds) {
        BatchGetCurrentPrescriptionsRequest request = BatchGetCurrentPrescriptionsRequest.newBuilder()
                .addAllPatientIds(ProtoValues.texts(patientIds))
                .build();
        return GrpcCalls.find(
                        stub,
                        deadline,
                        timed -> timed.batchGetCurrentPrescriptions(request),
                        cause -> new ServiceUnavailableException("pharmacy", cause))
                .map(BatchGetCurrentPrescriptionsResponse::getPatientsList)
                .orElse(List.of())
                .stream()
                .collect(Collectors.toMap(
                        patient -> UUID.fromString(patient.getPatientId()),
                        patient -> patient.getPrescriptionsList().stream()
                                .map(PrescriptionClient::read)
                                .toList()));
    }

    private static Prescription read(PrescriptionSummary prescription) {
        return new Prescription(
                UUID.fromString(prescription.getId()),
                UUID.fromString(prescription.getPractitionerId()),
                prescription.getCode(),
                prescription.getDisplay(),
                prescription.getDosage(),
                prescription.getRefillsLeft(),
                ProtoValues.instant(prescription.getIssuedAt()),
                prescription.hasSupplyUntil() ? ProtoValues.instant(prescription.getSupplyUntil()) : null);
    }
}
