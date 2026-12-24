package com.yahyaelomari.healthpack.bff.grpc;

import com.yahyaelomari.healthpack.bff.api.dto.Patient;
import com.yahyaelomari.healthpack.bff.exception.ServiceUnavailableException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.patient.BatchGetPatientsRequest;
import com.yahyaelomari.healthpack.proto.patient.BatchGetPatientsResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks patient-service for names and record numbers. */
@Component
public class PatientClient {

    private final PatientLookupServiceGrpc.PatientLookupServiceBlockingStub stub;
    private final Duration deadline;

    public PatientClient(GrpcChannelFactory channels, @Value("${healthpack.grpc.patient.deadline}") Duration deadline) {
        this.stub = PatientLookupServiceGrpc.newBlockingStub(channels.createChannel("patient"));
        this.deadline = deadline;
    }

    /** @return those that exist. Nobody may see more of them than the name, until {@link Patient#seenBy} */
    public List<Patient> find(Collection<UUID> ids) {
        BatchGetPatientsRequest request = BatchGetPatientsRequest.newBuilder()
                .addAllIds(ProtoValues.texts(ids))
                .build();
        return GrpcCalls.find(
                        stub,
                        deadline,
                        timed -> timed.batchGetPatients(request),
                        cause -> new ServiceUnavailableException("patient", cause))
                .map(BatchGetPatientsResponse::getPatientsList)
                .orElse(List.of())
                .stream()
                .map(found -> new Patient(
                        UUID.fromString(found.getId()), found.getMrn(), found.getFirstName(), found.getLastName()))
                .toList();
    }
}
