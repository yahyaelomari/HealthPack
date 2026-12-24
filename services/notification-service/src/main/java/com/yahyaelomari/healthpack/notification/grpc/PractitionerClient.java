package com.yahyaelomari.healthpack.notification.grpc;

import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.notification.exception.ContactUnavailableException;
import com.yahyaelomari.healthpack.proto.practitioner.GetPractitionerContactRequest;
import com.yahyaelomari.healthpack.proto.practitioner.GetPractitionerContactResponse;
import com.yahyaelomari.healthpack.proto.practitioner.PractitionerLookupServiceGrpc;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

// "scheduling" matches spring.grpc.client.channel.scheduling.target in application.properties
@Component
public class PractitionerClient {

    private final PractitionerLookupServiceGrpc.PractitionerLookupServiceBlockingStub stub;
    private final Duration deadline;

    public PractitionerClient(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.scheduling.deadline}") Duration deadline) {
        this.stub = PractitionerLookupServiceGrpc.newBlockingStub(channels.createChannel("scheduling"));
        this.deadline = deadline;
    }

    /** @return empty when there is no such practitioner */
    public Optional<Contact> contactOf(UUID practitionerId) {
        GetPractitionerContactRequest request = GetPractitionerContactRequest.newBuilder()
                .setId(practitionerId.toString())
                .build();
        return GrpcCalls.find(
                        stub,
                        deadline,
                        timed -> timed.getPractitionerContact(request),
                        cause -> new ContactUnavailableException("scheduling-service", cause))
                .filter(GetPractitionerContactResponse::getFound)
                .map(found -> Contact.of(found.getEmail(), found.getPhone(), false));
    }
}
