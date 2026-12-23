package com.yahyaelomari.healthpack.clinical.grpc;

import com.google.protobuf.Timestamp;
import com.yahyaelomari.healthpack.clinical.domain.Encounter;
import com.yahyaelomari.healthpack.clinical.repository.EncounterRepository;
import com.yahyaelomari.healthpack.common.grpc.RequestedIds;
import com.yahyaelomari.healthpack.proto.encounter.BatchGetEncountersRequest;
import com.yahyaelomari.healthpack.proto.encounter.BatchGetEncountersResponse;
import com.yahyaelomari.healthpack.proto.encounter.EncounterLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.time.Instant;
import java.util.Map;
import java.util.SequencedSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.grpc.server.service.GrpcService;

/**
 * Tells other services about visits, as encounter.proto describes. Only a HealthPack service gets in:
 * ServiceTokenServerAutoConfiguration in healthpack-common refuses every call without a service token.
 */
@GrpcService
@RequiredArgsConstructor
public class EncounterGrpcService extends EncounterLookupServiceGrpc.EncounterLookupServiceImplBase {

    private static final int MOST_IDS = 100;

    private final EncounterRepository encounters;

    @Override
    public void batchGetEncounters(
            BatchGetEncountersRequest request, StreamObserver<BatchGetEncountersResponse> answer) {
        SequencedSet<UUID> ids;
        try {
            ids = RequestedIds.read(request.getIdsList(), MOST_IDS);
        } catch (StatusRuntimeException e) {
            answer.onError(e);
            return;
        }
        Map<UUID, Encounter> found =
                encounters.findAllById(ids).stream().collect(Collectors.toMap(Encounter::getId, Function.identity()));

        BatchGetEncountersResponse.Builder response = BatchGetEncountersResponse.newBuilder();
        for (UUID id : ids) {
            Encounter encounter = found.get(id);
            if (encounter == null) {
                response.addMissingIds(id.toString());
            } else {
                response.addEncounters(summaryOf(encounter));
            }
        }
        answer.onNext(response.build());
        answer.onCompleted();
    }

    static EncounterSummary summaryOf(Encounter encounter) {
        // The names of the types and states are the same on both sides
        EncounterSummary.Builder summary = EncounterSummary.newBuilder()
                .setId(encounter.getId().toString())
                .setPatientId(encounter.getPatientId().toString())
                .setPractitionerId(encounter.getPractitionerId().toString())
                .setType(EncounterSummary.Type.valueOf(encounter.getType().name()))
                .setStatus(EncounterSummary.Status.valueOf(encounter.getStatus().name()))
                .setStartedAt(timestamp(encounter.getStartedAt()));
        if (encounter.getAppointmentId() != null) {
            summary.setAppointmentId(encounter.getAppointmentId().toString());
        }
        if (encounter.getEndedAt() != null) {
            summary.setEndedAt(timestamp(encounter.getEndedAt()));
        }
        return summary.build();
    }

    private static Timestamp timestamp(Instant time) {
        return Timestamp.newBuilder()
                .setSeconds(time.getEpochSecond())
                .setNanos(time.getNano())
                .build();
    }
}
