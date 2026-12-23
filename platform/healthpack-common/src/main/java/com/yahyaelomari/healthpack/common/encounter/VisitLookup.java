package com.yahyaelomari.healthpack.common.encounter;

import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.encounter.BatchGetEncountersRequest;
import com.yahyaelomari.healthpack.proto.encounter.EncounterLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.encounter.EncounterLookupServiceGrpc.EncounterLookupServiceBlockingStub;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import io.grpc.Channel;
import java.time.Duration;
import java.util.UUID;

/**
 * Asks clinical-service about a visit before another service adds something to it. Call it before a transaction starts,
 * so that a slow answer doesn't hold a database connection.
 *
 * <p>The visit can still be closed a moment after the answer. That is harmless: whoever ordered something did so while
 * the visit was open.
 */
public class VisitLookup {

    private final EncounterLookupServiceBlockingStub stub;
    private final Duration deadline;

    VisitLookup(Channel channel, Duration deadline) {
        this.stub = EncounterLookupServiceGrpc.newBlockingStub(channel);
        this.deadline = deadline;
    }

    /**
     * @throws VisitNotFoundException when there is no such visit
     * @throws StatusConflictException when it is finished or cancelled
     * @throws VisitsUnavailableException when nobody can tell at the moment
     */
    public EncounterSummary requireOpen(UUID encounterId) {
        BatchGetEncountersRequest request = BatchGetEncountersRequest.newBuilder()
                .addIds(encounterId.toString())
                .build();
        EncounterSummary visit = GrpcCalls.find(
                        stub, deadline, timed -> timed.batchGetEncounters(request), VisitsUnavailableException::new)
                .filter(answer -> answer.getEncountersCount() == 1)
                .orElseThrow(() -> new VisitNotFoundException(encounterId))
                .getEncounters(0);
        if (visit.getStatus() != EncounterSummary.Status.IN_PROGRESS) {
            throw new StatusConflictException("Encounter " + encounterId + " is closed, nothing can be added to it");
        }
        return visit;
    }
}
