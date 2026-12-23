package com.yahyaelomari.healthpack.identity.grpc;

import com.yahyaelomari.healthpack.identity.service.LinkedIds;
import com.yahyaelomari.healthpack.identity.service.UserLinkService;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import lombok.RequiredArgsConstructor;
import org.springframework.grpc.server.service.GrpcService;

/** Tells other services which patient or practitioner a login stands for. */
@GrpcService
@RequiredArgsConstructor
public class IdentityGrpcService extends IdentityServiceGrpc.IdentityServiceImplBase {

    private final UserLinkService userLinkService;

    @Override
    public void resolveSubject(ResolveSubjectRequest request, StreamObserver<ResolveSubjectResponse> observer) {
        if (request.getSubject().isBlank()) {
            observer.onError(Status.INVALID_ARGUMENT
                    .withDescription("subject is required")
                    .asRuntimeException());
            return;
        }
        LinkedIds ids = userLinkService.resolve(request.getSubject());
        ResolveSubjectResponse.Builder response = ResolveSubjectResponse.newBuilder();
        if (ids.patientId() != null) {
            response.setPatientId(ids.patientId().toString());
        }
        if (ids.practitionerId() != null) {
            response.setPractitionerId(ids.practitionerId().toString());
        }
        observer.onNext(response.build());
        observer.onCompleted();
    }
}
