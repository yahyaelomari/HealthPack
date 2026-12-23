package com.yahyaelomari.healthpack.identity.grpc;

import com.yahyaelomari.healthpack.common.grpc.RequestedIds;
import com.yahyaelomari.healthpack.identity.domain.ConsentScope;
import com.yahyaelomari.healthpack.identity.service.ConsentService;
import com.yahyaelomari.healthpack.identity.service.LinkedIds;
import com.yahyaelomari.healthpack.identity.service.UserLinkService;
import com.yahyaelomari.healthpack.proto.identity.CheckConsentRequest;
import com.yahyaelomari.healthpack.proto.identity.CheckConsentResponse;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.grpc.server.service.GrpcService;

/**
 * Tells other services which patient or practitioner a login stands for, and what a patient allows. Only a HealthPack
 * service gets in: ServiceTokenServerAutoConfiguration in healthpack-common refuses every call without a service token.
 */
@GrpcService
@RequiredArgsConstructor
public class IdentityGrpcService extends IdentityServiceGrpc.IdentityServiceImplBase {

    private final UserLinkService userLinkService;
    private final ConsentService consents;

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

    @Override
    public void checkConsent(CheckConsentRequest request, StreamObserver<CheckConsentResponse> observer) {
        UUID patientId;
        ConsentScope scope;
        try {
            patientId = RequestedIds.read(List.of(request.getPatientId()), 1).getFirst();
            scope = scopeOf(request);
        } catch (StatusRuntimeException e) {
            observer.onError(e);
            return;
        }
        observer.onNext(CheckConsentResponse.newBuilder()
                .setGranted(consents.isGranted(patientId, scope))
                .build());
        observer.onCompleted();
    }

    private static ConsentScope scopeOf(CheckConsentRequest request) {
        return switch (request.getScope()) {
            case AI_ASSISTANT -> ConsentScope.AI_ASSISTANT;
            // Not a plain "no": the caller forgot the scope, or knows one that this service doesn't
            case CONSENT_SCOPE_UNSPECIFIED, UNRECOGNIZED ->
                throw Status.INVALID_ARGUMENT
                        .withDescription("a known scope is required")
                        .asRuntimeException();
        };
    }
}
