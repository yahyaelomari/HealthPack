package com.yahyaelomari.healthpack.scheduling.grpc;

import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import com.yahyaelomari.healthpack.scheduling.exception.PatientServiceUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

// "patient" channel name matches spring.grpc.client.channel.patient.target
// in application.properties.
@Component
public class PatientClient {

    private final PatientLookupServiceGrpc.PatientLookupServiceBlockingStub stub;
    private final Duration deadline;

    public PatientClient(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.patient.deadline}") Duration deadline) {
        this.stub = PatientLookupServiceGrpc.newBlockingStub(channels.createChannel("patient"));
        this.deadline = deadline;
    }

    /** Only a yes is cached: a patient who isn't there now can be registered a second later. */
    @Cacheable(cacheNames = "patient-exists", unless = "!#result")
    public boolean exists(UUID patientId) {
        GetPatientRequest request = GetPatientRequest.newBuilder().setId(patientId.toString()).build();
        return GrpcCalls.find(
                        stub, deadline, timed -> timed.getPatient(request), PatientServiceUnavailableException::new)
                .map(GetPatientResponse::getFound)
                .orElse(false);
    }
}
