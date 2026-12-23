package com.yahyaelomari.healthpack.identity.grpc;

import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.identity.exception.PatientServiceUnavailableException;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

// "patient" channel name matches spring.grpc.client.channel.patient.target
// in application.properties.
@Component
public class PatientClient {

    private final PatientLookupServiceGrpc.PatientLookupServiceBlockingStub stub;
    private final Duration deadline;

    public PatientClient(GrpcChannelFactory channels, @Value("${healthpack.grpc.patient.deadline}") Duration deadline) {
        this.stub = PatientLookupServiceGrpc.newBlockingStub(channels.createChannel("patient"));
        this.deadline = deadline;
    }

    public boolean exists(UUID patientId) {
        GetPatientRequest request =
                GetPatientRequest.newBuilder().setId(patientId.toString()).build();
        return GrpcCalls.find(
                        stub, deadline, timed -> timed.getPatient(request), PatientServiceUnavailableException::new)
                .map(GetPatientResponse::getFound)
                .orElse(false);
    }
}
