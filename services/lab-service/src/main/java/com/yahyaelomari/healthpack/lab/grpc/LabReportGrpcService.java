package com.yahyaelomari.healthpack.lab.grpc;

import com.google.protobuf.Timestamp;
import com.yahyaelomari.healthpack.common.grpc.RequestedIds;
import com.yahyaelomari.healthpack.lab.domain.Flag;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.LabResult;
import com.yahyaelomari.healthpack.lab.domain.OrderStatus;
import com.yahyaelomari.healthpack.lab.repository.LabOrderRepository;
import com.yahyaelomari.healthpack.lab.repository.LabResultRepository;
import com.yahyaelomari.healthpack.proto.lab.BatchGetLatestValuesRequest;
import com.yahyaelomari.healthpack.proto.lab.BatchGetLatestValuesResponse;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportRequest;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportResponse;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportResponse.Outcome;
import com.yahyaelomari.healthpack.proto.lab.LabReportLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.lab.LabValue;
import com.yahyaelomari.healthpack.proto.lab.PatientValues;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.SequencedSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.grpc.server.service.GrpcService;

/**
 * Tells other services what came back from the laboratory, as lab.proto describes. Only a HealthPack service gets in:
 * ServiceTokenServerAutoConfiguration in healthpack-common refuses every call without a service token.
 */
@GrpcService
@RequiredArgsConstructor
public class LabReportGrpcService extends LabReportLookupServiceGrpc.LabReportLookupServiceImplBase {

    private static final int MOST_IDS = 100;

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

    @Override
    public void batchGetLatestValues(
            BatchGetLatestValuesRequest request, StreamObserver<BatchGetLatestValuesResponse> answer) {
        SequencedSet<UUID> patients;
        try {
            patients = RequestedIds.read(request.getPatientIdsList(), MOST_IDS);
        } catch (StatusRuntimeException e) {
            answer.onError(e);
            return;
        }
        Map<UUID, List<LabResult>> found =
                results.findLatest(patients).stream().collect(Collectors.groupingBy(LabResult::getPatientId));

        BatchGetLatestValuesResponse.Builder response = BatchGetLatestValuesResponse.newBuilder();
        for (UUID patient : patients) {
            response.addPatients(PatientValues.newBuilder()
                    .setPatientId(patient.toString())
                    .addAllValues(found.getOrDefault(patient, List.of()).stream()
                            .map(LabReportGrpcService::message)
                            .toList()));
        }
        answer.onNext(response.build());
        answer.onCompleted();
    }

    private static LabValue message(LabResult result) {
        LabValue.Builder message = LabValue.newBuilder()
                .setLabOrderId(result.getLabOrderId().toString())
                .setCode(result.getCode())
                .setDisplay(result.getDisplay())
                // With all its zeros: 4.10 was measured more exactly than 4.1
                .setValue(result.getValue().toPlainString())
                .setUnit(result.getUnit())
                .setMeasuredAt(timestamp(result.getMeasuredAt()));
        if (result.getReferenceLow() != null) {
            message.setReferenceLow(result.getReferenceLow().toPlainString());
        }
        if (result.getReferenceHigh() != null) {
            message.setReferenceHigh(result.getReferenceHigh().toPlainString());
        }
        if (result.getFlag() != null) {
            message.setFlag(result.getFlag().name());
        }
        return message.build();
    }

    static Timestamp timestamp(Instant time) {
        return Timestamp.newBuilder()
                .setSeconds(time.getEpochSecond())
                .setNanos(time.getNano())
                .build();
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
