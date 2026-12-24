package com.yahyaelomari.healthpack.bff.grpc;

import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.common.security.IdentityUnavailableException;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks identity-service which records a login stands for. */
@Component
public class IdentityClient {

    private final IdentityServiceGrpc.IdentityServiceBlockingStub stub;
    private final Duration deadline;

    // "identity" matches spring.grpc.client.channel.identity.target in application.properties, and so on for the others
    public IdentityClient(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.identity.deadline}") Duration deadline) {
        this.stub = IdentityServiceGrpc.newBlockingStub(channels.createChannel("identity"));
        this.deadline = deadline;
    }

    /**
     * Not cached: unlinking a login has to take its access away at once.
     *
     * @throws IdentityUnavailableException when there is no answer; never treat that as "no record"
     */
    public LoginRecords recordsOf(String subject) {
        ResolveSubjectRequest request =
                ResolveSubjectRequest.newBuilder().setSubject(subject).build();
        ResolveSubjectResponse records = GrpcCalls.find(
                        stub, deadline, timed -> timed.resolveSubject(request), IdentityUnavailableException::new)
                .orElseGet(ResolveSubjectResponse::getDefaultInstance);
        return new LoginRecords(
                records.hasPatientId() ? UUID.fromString(records.getPatientId()) : null,
                records.hasPractitionerId() ? UUID.fromString(records.getPractitionerId()) : null);
    }
}
