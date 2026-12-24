package com.yahyaelomari.healthpack.clinical.grpc;

import com.yahyaelomari.healthpack.clinical.repository.TimelineRepository;
import com.yahyaelomari.healthpack.common.grpc.RequestedIds;
import com.yahyaelomari.healthpack.proto.timeline.BatchGetTimelinesRequest;
import com.yahyaelomari.healthpack.proto.timeline.BatchGetTimelinesResponse;
import com.yahyaelomari.healthpack.proto.timeline.PatientTimeline;
import com.yahyaelomari.healthpack.proto.timeline.TimelineEntry;
import com.yahyaelomari.healthpack.proto.timeline.TimelineLookupServiceGrpc;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.grpc.server.service.GrpcService;

/**
 * Tells other services what happened to patients, as timeline.proto describes. Only a HealthPack service gets in:
 * ServiceTokenServerAutoConfiguration in healthpack-common refuses every call without a service token.
 */
@GrpcService
@RequiredArgsConstructor
public class TimelineGrpcService extends TimelineLookupServiceGrpc.TimelineLookupServiceImplBase {

    private static final int MOST_IDS = 100;
    private static final int MOST_ENTRIES = 50;
    private static final int USUAL_ENTRIES = 10;

    private final TimelineRepository timeline;

    @Override
    public void batchGetTimelines(BatchGetTimelinesRequest request, StreamObserver<BatchGetTimelinesResponse> answer) {
        SequencedSet<UUID> patients;
        int limit;
        try {
            patients = RequestedIds.read(request.getPatientIdsList(), MOST_IDS);
            limit = limitOf(request);
        } catch (StatusRuntimeException e) {
            answer.onError(e);
            return;
        }
        Map<UUID, List<TimelineEntry>> found = timeline.findLatest(patients.toArray(UUID[]::new), limit).stream()
                .collect(Collectors.groupingBy(
                        com.yahyaelomari.healthpack.clinical.domain.TimelineEntry::getPatientId,
                        Collectors.mapping(TimelineGrpcService::message, Collectors.toList())));

        BatchGetTimelinesResponse.Builder response = BatchGetTimelinesResponse.newBuilder();
        for (UUID patient : patients) {
            response.addPatients(PatientTimeline.newBuilder()
                    .setPatientId(patient.toString())
                    .addAllEntries(found.getOrDefault(patient, List.of())));
        }
        answer.onNext(response.build());
        answer.onCompleted();
    }

    private static int limitOf(BatchGetTimelinesRequest request) {
        int limit = request.getLimit();
        if (limit < 0 || limit > MOST_ENTRIES) {
            throw Status.INVALID_ARGUMENT
                    .withDescription("limit is 1 to " + MOST_ENTRIES)
                    .asRuntimeException();
        }
        return limit == 0 ? USUAL_ENTRIES : limit;
    }

    private static TimelineEntry message(com.yahyaelomari.healthpack.clinical.domain.TimelineEntry entry) {
        TimelineEntry.Builder message = TimelineEntry.newBuilder()
                .setId(entry.getId().toString())
                // The names of the kinds are the same on both sides
                .setKind(TimelineEntry.Kind.valueOf(entry.getKind().name()))
                .setEncounterId(entry.getEncounterId().toString())
                .setPractitionerId(entry.getPractitionerId().toString())
                .setHappenedAt(EncounterGrpcService.timestamp(entry.getHappenedAt()));
        Optional.ofNullable(entry.getVisitType()).map(Enum::name).ifPresent(message::setVisitType);
        Optional.ofNullable(entry.getStatus()).ifPresent(message::setStatus);
        Optional.ofNullable(entry.getCode()).ifPresent(message::setCode);
        Optional.ofNullable(entry.getText()).ifPresent(message::setText);
        // The column always has three decimals. Nobody measured the zeros at the end
        Optional.ofNullable(entry.getValue())
                .map(value -> value.stripTrailingZeros().toPlainString())
                .ifPresent(message::setValue);
        Optional.ofNullable(entry.getUnit()).ifPresent(message::setUnit);
        return message.build();
    }
}
