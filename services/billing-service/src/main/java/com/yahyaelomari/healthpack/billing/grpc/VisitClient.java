package com.yahyaelomari.healthpack.billing.grpc;

import com.yahyaelomari.healthpack.billing.domain.VisitType;
import com.yahyaelomari.healthpack.common.encounter.VisitsUnavailableException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.encounter.BatchGetEncountersRequest;
import com.yahyaelomari.healthpack.proto.encounter.EncounterLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import jakarta.annotation.Nullable;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/**
 * Asks clinical-service about a visit. VisitLookup in healthpack-common doesn't fit: it wants a visit that is still
 * open, and only a finished one is charged.
 */
@Component
public class VisitClient {

    private final EncounterLookupServiceGrpc.EncounterLookupServiceBlockingStub stub;
    private final Duration deadline;

    // "clinical" matches spring.grpc.client.channel.clinical.target in application.properties
    public VisitClient(GrpcChannelFactory channels, @Value("${healthpack.grpc.clinical.deadline}") Duration deadline) {
        this.stub = EncounterLookupServiceGrpc.newBlockingStub(channels.createChannel("clinical"));
        this.deadline = deadline;
    }

    /**
     * @return empty when there is no such visit
     * @throws VisitsUnavailableException when nobody can tell at the moment
     */
    public Optional<Visit> find(UUID encounterId) {
        BatchGetEncountersRequest request = BatchGetEncountersRequest.newBuilder()
                .addIds(encounterId.toString())
                .build();
        return GrpcCalls.find(
                        stub, deadline, timed -> timed.batchGetEncounters(request), VisitsUnavailableException::new)
                .flatMap(answer -> answer.getEncountersList().stream().findFirst())
                .map(visit -> new Visit(UUID.fromString(visit.getPatientId()), typeOf(visit)));
    }

    @Nullable
    private static VisitType typeOf(EncounterSummary visit) {
        return switch (visit.getType()) {
            case AMBULATORY -> VisitType.AMBULATORY;
            case EMERGENCY -> VisitType.EMERGENCY;
            case INPATIENT -> VisitType.INPATIENT;
            case VIRTUAL -> VisitType.VIRTUAL;
            case TYPE_UNSPECIFIED, UNRECOGNIZED -> null;
        };
    }
}
