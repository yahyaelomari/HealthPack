package com.yahyaelomari.healthpack.scheduling.grpc;

import com.yahyaelomari.healthpack.common.grpc.RequestedIds;
import com.yahyaelomari.healthpack.proto.practitioner.GetPractitionerContactRequest;
import com.yahyaelomari.healthpack.proto.practitioner.GetPractitionerContactResponse;
import com.yahyaelomari.healthpack.proto.practitioner.PractitionerLookupServiceGrpc;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.grpc.server.service.GrpcService;

/**
 * Tells other services where to reach a practitioner, as practitioner.proto describes. Only a HealthPack service gets
 * in: ServiceTokenServerAutoConfiguration in healthpack-common refuses every call without a service token.
 */
@GrpcService
@RequiredArgsConstructor
public class PractitionerGrpcService extends PractitionerLookupServiceGrpc.PractitionerLookupServiceImplBase {

    private final PractitionerRepository practitioners;

    @Override
    public void getPractitionerContact(
            GetPractitionerContactRequest request, StreamObserver<GetPractitionerContactResponse> answer) {
        UUID id;
        try {
            id = RequestedIds.read(List.of(request.getId()), 1).getFirst();
        } catch (StatusRuntimeException e) {
            answer.onError(e);
            return;
        }
        answer.onNext(practitioners
                .findById(id)
                .map(PractitionerGrpcService::contactOf)
                .orElseGet(GetPractitionerContactResponse::getDefaultInstance));
        answer.onCompleted();
    }

    private static GetPractitionerContactResponse contactOf(Practitioner practitioner) {
        return GetPractitionerContactResponse.newBuilder()
                .setFound(true)
                .setEmail(Objects.requireNonNullElse(practitioner.getEmail(), ""))
                .setPhone(Objects.requireNonNullElse(practitioner.getPhone(), ""))
                .build();
    }
}
