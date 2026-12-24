package com.yahyaelomari.healthpack.chat.grpc;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.common.security.IdentityUnavailableException;
import com.yahyaelomari.healthpack.common.security.Roles;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Asks identity-service which records the caller's login stands for. */
@Component
public class CallerLookup {

    private final IdentityServiceGrpc.IdentityServiceBlockingStub stub;
    private final Duration deadline;

    public CallerLookup(GrpcChannelFactory channels, @Value("${healthpack.grpc.identity.deadline}") Duration deadline) {
        this.stub = IdentityServiceGrpc.newBlockingStub(channels.createChannel("identity"));
        this.deadline = deadline;
    }

    /**
     * Not cached: unlinking a login has to take its access away at once.
     *
     * @throws IdentityUnavailableException when there is no answer; never treat that as "no record"
     */
    public Caller current() {
        Authentication login = Objects.requireNonNull(
                SecurityContextHolder.getContext().getAuthentication(),
                "SecurityConfig lets nobody in without a login");
        ResolveSubjectRequest request =
                ResolveSubjectRequest.newBuilder().setSubject(login.getName()).build();
        ResolveSubjectResponse records = GrpcCalls.find(
                        stub, deadline, timed -> timed.resolveSubject(request), IdentityUnavailableException::new)
                .orElseGet(ResolveSubjectResponse::getDefaultInstance);
        // The link says whose record it is, and the role whether it still counts
        return new Caller(
                login.getName(),
                records.hasPatientId() && has(login, Roles.PATIENT) ? UUID.fromString(records.getPatientId()) : null,
                records.hasPractitionerId() && has(login, Roles.PRACTITIONER)
                        ? UUID.fromString(records.getPractitionerId())
                        : null);
    }

    private static boolean has(Authentication login, String role) {
        return login.getAuthorities().stream().anyMatch(authority -> ("ROLE_" + role).equals(authority.getAuthority()));
    }
}
