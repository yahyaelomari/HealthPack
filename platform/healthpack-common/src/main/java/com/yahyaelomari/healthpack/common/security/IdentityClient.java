package com.yahyaelomari.healthpack.common.security;

import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import io.grpc.Channel;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/** Asks identity-service which patient a login stands for. */
class IdentityClient implements LinkedPatientLookup {

    private final IdentityServiceGrpc.IdentityServiceBlockingStub stub;
    private final Duration deadline;

    IdentityClient(Channel channel, Duration deadline) {
        this.stub = IdentityServiceGrpc.newBlockingStub(channel);
        this.deadline = deadline;
    }

    // Not cached: unlinking a login has to take its access away at once.
    @Override
    public Optional<UUID> patientOf(String subject) {
        ResolveSubjectRequest request =
                ResolveSubjectRequest.newBuilder().setSubject(subject).build();
        return GrpcCalls.find(stub, deadline, timed -> timed.resolveSubject(request), IdentityUnavailableException::new)
                .filter(ResolveSubjectResponse::hasPatientId)
                .map(response -> UUID.fromString(response.getPatientId()));
    }
}
