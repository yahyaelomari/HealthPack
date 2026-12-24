package com.yahyaelomari.healthpack.document.grpc;

import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.document.exception.SchedulingServiceUnavailableException;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetPractitionersRequest;
import com.yahyaelomari.healthpack.proto.appointment.PractitionerSummary;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

// "scheduling" matches spring.grpc.client.channel.scheduling.target in application.properties
@Component
public class PractitionerClient {

    private final AppointmentLookupServiceGrpc.AppointmentLookupServiceBlockingStub stub;
    private final Duration deadline;

    public PractitionerClient(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.scheduling.deadline}") Duration deadline) {
        this.stub = AppointmentLookupServiceGrpc.newBlockingStub(channels.createChannel("scheduling"));
        this.deadline = deadline;
    }

    /** @return empty when there is no such practitioner */
    public Optional<String> nameOf(UUID practitionerId) {
        BatchGetPractitionersRequest request = BatchGetPractitionersRequest.newBuilder()
                .addIds(practitionerId.toString())
                .build();
        return GrpcCalls.find(
                        stub,
                        deadline,
                        timed -> timed.batchGetPractitioners(request),
                        SchedulingServiceUnavailableException::new)
                .flatMap(answer -> answer.getPractitionersList().stream().findFirst())
                .map(PractitionerSummary::getFullName);
    }
}
