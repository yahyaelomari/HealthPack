package com.yahyaelomari.healthpack.notification.grpc;

import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.notification.exception.PatientServiceUnavailableException;
import com.yahyaelomari.healthpack.proto.patient.GetPatientContactRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientContactResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

// "patient" matches spring.grpc.client.channel.patient.target in application.properties
@Component
public class PatientClient {

    private final PatientLookupServiceGrpc.PatientLookupServiceBlockingStub stub;
    private final Duration deadline;

    public PatientClient(GrpcChannelFactory channels, @Value("${healthpack.grpc.patient.deadline}") Duration deadline) {
        this.stub = PatientLookupServiceGrpc.newBlockingStub(channels.createChannel("patient"));
        this.deadline = deadline;
    }

    /** @return empty when there is no such patient */
    public Optional<Contact> contactOf(UUID patientId) {
        GetPatientContactRequest request = GetPatientContactRequest.newBuilder()
                .setId(patientId.toString())
                .build();
        return GrpcCalls.find(
                        stub,
                        deadline,
                        timed -> timed.getPatientContact(request),
                        PatientServiceUnavailableException::new)
                .filter(GetPatientContactResponse::getFound)
                .map(found -> new Contact(orNull(found.getEmail()), orNull(found.getPhone()), found.getDoNotContact()));
    }

    private static String orNull(String value) {
        return value.isBlank() ? null : value;
    }
}
