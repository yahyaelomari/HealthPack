package com.yahyaelomari.healthpack.scheduling.grpc;

import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import com.yahyaelomari.healthpack.scheduling.exception.PatientServiceUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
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

    /** Only an active patient is cached: one who is missing now can be registered a second later. */
    @Cacheable(cacheNames = "patient-state", unless = "#result.name() != 'ACTIVE'")
    public PatientState stateOf(UUID patientId) {
        GetPatientRequest request = GetPatientRequest.newBuilder().setId(patientId.toString()).build();
        return GrpcCalls.find(
                        stub, deadline, timed -> timed.getPatient(request), PatientServiceUnavailableException::new)
                .filter(GetPatientResponse::getFound)
                .map(patient -> patient.getClosed() ? PatientState.CLOSED : PatientState.ACTIVE)
                .orElse(PatientState.MISSING);
    }

    /** They left or died. Otherwise they would count as active until the entry is too old. */
    @CacheEvict(cacheNames = "patient-state")
    public void forget(UUID patientId) {
        // The annotation does it
    }
}
