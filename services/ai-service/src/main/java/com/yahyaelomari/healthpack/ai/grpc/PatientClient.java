package com.yahyaelomari.healthpack.ai.grpc;

import com.yahyaelomari.healthpack.ai.domain.Identifiers;
import com.yahyaelomari.healthpack.ai.exception.UnavailableException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.patient.GetPatientContactRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientContactResponse;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc.PatientLookupServiceBlockingStub;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks patient-service what must not leave with a text. */
@Component
public class PatientClient {

    private final PatientLookupServiceBlockingStub stub;
    private final Duration deadline;

    public PatientClient(GrpcChannelFactory channels, @Value("${healthpack.grpc.patient.deadline}") Duration deadline) {
        this.stub = PatientLookupServiceGrpc.newBlockingStub(channels.createChannel("patient"));
        this.deadline = deadline;
    }

    /**
     * Asked for each time and not kept, because a name or a phone number can change.
     *
     * @return empty when there is no such patient
     */
    public Optional<Identifiers> identifiersOf(UUID patientId) {
        GetPatientRequest who =
                GetPatientRequest.newBuilder().setId(patientId.toString()).build();
        GetPatientContactRequest where = GetPatientContactRequest.newBuilder()
                .setId(patientId.toString())
                .build();
        return ask(timed -> timed.getPatient(who))
                .filter(GetPatientResponse::getFound)
                .map(patient -> {
                    GetPatientContactResponse contact = ask(timed -> timed.getPatientContact(where))
                            .orElseGet(GetPatientContactResponse::getDefaultInstance);
                    return Identifiers.of(
                            patient.getFirstName(),
                            patient.getLastName(),
                            patient.getMrn(),
                            contact.getEmail(),
                            contact.getPhone());
                });
    }

    private <R> Optional<R> ask(Function<PatientLookupServiceBlockingStub, R> call) {
        return GrpcCalls.find(
                stub, deadline, call, e -> new UnavailableException("patient-service is not answering", e));
    }
}
