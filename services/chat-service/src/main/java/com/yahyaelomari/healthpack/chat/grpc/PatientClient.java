package com.yahyaelomari.healthpack.chat.grpc;

import com.yahyaelomari.healthpack.chat.exception.PatientNotFoundException;
import com.yahyaelomari.healthpack.chat.exception.PatientsUnavailableException;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks patient-service whether there is such a patient. */
@Component
public class PatientClient {

    private final PatientLookupServiceGrpc.PatientLookupServiceBlockingStub stub;
    private final Duration deadline;

    public PatientClient(GrpcChannelFactory channels, @Value("${healthpack.grpc.patient.deadline}") Duration deadline) {
        this.stub = PatientLookupServiceGrpc.newBlockingStub(channels.createChannel("patient"));
        this.deadline = deadline;
    }

    /** @throws StatusConflictException for somebody who left the clinic or died */
    public void requireActive(UUID patientId) {
        GetPatientRequest request =
                GetPatientRequest.newBuilder().setId(patientId.toString()).build();
        GetPatientResponse patient = GrpcCalls.find(
                        stub, deadline, timed -> timed.getPatient(request), PatientsUnavailableException::new)
                .filter(GetPatientResponse::getFound)
                .orElseThrow(() -> new PatientNotFoundException(patientId));
        if (patient.getClosed()) {
            throw new StatusConflictException("Patient " + patientId + " is no longer active");
        }
    }
}
