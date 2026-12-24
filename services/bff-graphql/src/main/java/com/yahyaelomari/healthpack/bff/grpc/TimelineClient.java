package com.yahyaelomari.healthpack.bff.grpc;

import com.yahyaelomari.healthpack.bff.api.dto.TimelineEntry;
import com.yahyaelomari.healthpack.bff.api.dto.TimelineKind;
import com.yahyaelomari.healthpack.bff.exception.ServiceUnavailableException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.timeline.BatchGetTimelinesRequest;
import com.yahyaelomari.healthpack.proto.timeline.BatchGetTimelinesResponse;
import com.yahyaelomari.healthpack.proto.timeline.TimelineLookupServiceGrpc;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks clinical-service what happened to patients. */
@Component
public class TimelineClient {

    private final TimelineLookupServiceGrpc.TimelineLookupServiceBlockingStub stub;
    private final Duration deadline;

    public TimelineClient(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.clinical.deadline}") Duration deadline) {
        this.stub = TimelineLookupServiceGrpc.newBlockingStub(channels.createChannel("clinical"));
        this.deadline = deadline;
    }

    /** @return the latest entries of each patient, the newest first */
    public Map<UUID, List<TimelineEntry>> latest(Collection<UUID> patientIds) {
        BatchGetTimelinesRequest request = BatchGetTimelinesRequest.newBuilder()
                .addAllPatientIds(ProtoValues.texts(patientIds))
                .build();
        return GrpcCalls.find(
                        stub,
                        deadline,
                        timed -> timed.batchGetTimelines(request),
                        cause -> new ServiceUnavailableException("clinical", cause))
                .map(BatchGetTimelinesResponse::getPatientsList)
                .orElse(List.of())
                .stream()
                .collect(Collectors.toMap(
                        patient -> UUID.fromString(patient.getPatientId()),
                        patient -> patient.getEntriesList().stream()
                                .map(TimelineClient::read)
                                .flatMap(Optional::stream)
                                .toList()));
    }

    /** Empty for a kind that clinical-service has and the schema doesn't. The app couldn't show it anyway. */
    private static Optional<TimelineEntry> read(com.yahyaelomari.healthpack.proto.timeline.TimelineEntry entry) {
        return kindOf(entry)
                .map(kind -> new TimelineEntry(
                        UUID.fromString(entry.getId()),
                        kind,
                        UUID.fromString(entry.getEncounterId()),
                        UUID.fromString(entry.getPractitionerId()),
                        ProtoValues.instant(entry.getHappenedAt()),
                        ProtoValues.orNull(entry.hasVisitType(), entry.getVisitType()),
                        ProtoValues.orNull(entry.hasStatus(), entry.getStatus()),
                        ProtoValues.orNull(entry.hasCode(), entry.getCode()),
                        ProtoValues.orNull(entry.hasText(), entry.getText()),
                        ProtoValues.orNull(entry.hasValue(), entry.getValue()),
                        ProtoValues.orNull(entry.hasUnit(), entry.getUnit())));
    }

    private static Optional<TimelineKind> kindOf(com.yahyaelomari.healthpack.proto.timeline.TimelineEntry entry) {
        return switch (entry.getKind()) {
            case VISIT -> Optional.of(TimelineKind.VISIT);
            case OBSERVATION -> Optional.of(TimelineKind.OBSERVATION);
            case CONDITION -> Optional.of(TimelineKind.CONDITION);
            case LAB_REPORT -> Optional.of(TimelineKind.LAB_REPORT);
            case KIND_UNSPECIFIED, UNRECOGNIZED -> Optional.empty();
        };
    }
}
