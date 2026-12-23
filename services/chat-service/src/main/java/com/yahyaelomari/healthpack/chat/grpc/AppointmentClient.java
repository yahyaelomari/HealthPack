package com.yahyaelomari.healthpack.chat.grpc;

import com.yahyaelomari.healthpack.chat.exception.AppointmentsUnavailableException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.appointment.HaveMetRequest;
import com.yahyaelomari.healthpack.proto.appointment.HaveMetResponse;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks scheduling-service who treats whom. */
@Component
public class AppointmentClient {

    private final AppointmentLookupServiceGrpc.AppointmentLookupServiceBlockingStub stub;
    private final Duration deadline;

    public AppointmentClient(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.scheduling.deadline}") Duration deadline) {
        this.stub = AppointmentLookupServiceGrpc.newBlockingStub(channels.createChannel("scheduling"));
        this.deadline = deadline;
    }

    /** Whether they had an appointment, or will. */
    public boolean haveMet(UUID patientId, UUID practitionerId) {
        HaveMetRequest request = HaveMetRequest.newBuilder()
                .setPatientId(patientId.toString())
                .setPractitionerId(practitionerId.toString())
                .build();
        return GrpcCalls.find(stub, deadline, timed -> timed.haveMet(request), AppointmentsUnavailableException::new)
                .filter(HaveMetResponse::getMet)
                .isPresent();
    }
}
