package com.yahyaelomari.healthpack.lab.grpc;

import com.yahyaelomari.healthpack.common.grpc.RequestedIds;
import com.yahyaelomari.healthpack.lab.domain.Flag;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.LabResult;
import com.yahyaelomari.healthpack.lab.domain.OrderStatus;
import com.yahyaelomari.healthpack.lab.repository.LabOrderRepository;
import com.yahyaelomari.healthpack.lab.repository.LabResultRepository;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportRequest;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportResponse;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportResponse.Outcome;
import com.yahyaelomari.healthpack.proto.lab.LabReportLookupServiceGrpc;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.grpc.server.service.GrpcService;

/**
 * Tells other services what came back for an order, as lab.proto describes. Only a HealthPack service gets in:
 * ServiceTokenServerAutoConfiguration in healthpack-common refuses every call without a service token.
 */
@GrpcService
@RequiredArgsConstructor
public class LabReportGrpcService extends LabReportLookupServiceGrpc.LabReportLookupServiceImplBase {

    private final LabOrderRepository orders;
    private final LabResultRepository results;

    @Override
    public void getLabReport(GetLabReportRequest request, StreamObserver<GetLabReportResponse> answer) {
        UUID id;
        try {
            id = RequestedIds.read(List.of(request.getLabOrderId()), 1).getFirst();
        } catch (StatusRuntimeException e) {
            answer.onError(e);
            return;
        }
        answer.onNext(orders.findById(id)
                .filter(order -> order.getStatus() == OrderStatus.RESULTED)
                .map(this::reportOf)
                .orElseGet(GetLabReportResponse::getDefaultInstance));
        answer.onCompleted();
    }

    private GetLabReportResponse reportOf(LabOrder order) {
        return GetLabReportResponse.newBuilder()
                .setFound(true)
                .setCode(order.getCode())
                .setDisplay(order.getDisplay())
                .setOutcome(outcomeOf(results.findByLabOrderIdOrderByCode(order.getId())))
                .build();
    }

    /** What matters most about all values together. */
    private static Outcome outcomeOf(List<LabResult> values) {
        if (values.stream().anyMatch(LabResult::isCritical)) {
            return Outcome.CRITICAL;
        }
        Set<Flag> flags = new HashSet<>();
        values.forEach(value -> flags.add(value.getFlag()));
        if (flags.contains(Flag.LOW) || flags.contains(Flag.HIGH)) {
            return Outcome.ABNORMAL;
        }
        return flags.equals(Set.of(Flag.NORMAL)) ? Outcome.NORMAL : Outcome.OUTCOME_UNSPECIFIED;
    }
}
