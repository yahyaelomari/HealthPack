package com.yahyaelomari.healthpack.pharmacy.grpc;

import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.common.terminology.TerminologyUnavailableException;
import com.yahyaelomari.healthpack.pharmacy.domain.Interaction;
import com.yahyaelomari.healthpack.pharmacy.domain.Severity;
import com.yahyaelomari.healthpack.pharmacy.exception.InteractionsUnknownException;
import com.yahyaelomari.healthpack.proto.terminology.CheckInteractionsRequest;
import com.yahyaelomari.healthpack.proto.terminology.CheckInteractionsResponse;
import com.yahyaelomari.healthpack.proto.terminology.DrugInteraction;
import com.yahyaelomari.healthpack.proto.terminology.TerminologyServiceGrpc;
import com.yahyaelomari.healthpack.proto.terminology.TerminologyServiceGrpc.TerminologyServiceBlockingStub;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/**
 * Asks terminology-service which drugs act on each other. Call it before a transaction starts, so that a slow answer
 * doesn't hold a database connection.
 */
// "terminology" matches spring.grpc.client.channel.terminology.target in application.properties
@Component
public class InteractionClient {

    /** terminology-service compares at most 100 drugs at once, and the new one is always among them. */
    private static final int MOST_OTHERS = 99;

    private final TerminologyServiceBlockingStub stub;
    private final Duration deadline;

    public InteractionClient(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.terminology.deadline}") Duration deadline) {
        this.stub = TerminologyServiceGrpc.newBlockingStub(channels.createChannel("terminology"));
        this.deadline = deadline;
    }

    /**
     * @param drug RxNorm, the new one
     * @param others RxNorm, those that the patient already takes
     * @return what the new drug takes part in, the worst first. How the others act on each other was decided when they
     *     were prescribed
     * @throws InteractionsUnknownException when terminology-service doesn't know one of the drugs
     * @throws TerminologyUnavailableException when nobody can tell at the moment
     */
    public List<Interaction> find(String drug, Collection<String> others) {
        List<String> all = List.copyOf(others);
        List<Interaction> found = new ArrayList<>();
        for (int from = 0; from < all.size(); from += MOST_OTHERS) {
            found.addAll(ask(drug, all.subList(from, Math.min(from + MOST_OTHERS, all.size()))));
        }
        found.sort(Comparator.comparing(Interaction::severity));
        return found;
    }

    private List<Interaction> ask(String drug, List<String> others) {
        CheckInteractionsRequest request = CheckInteractionsRequest.newBuilder()
                .addRxnormCodes(drug)
                .addAllRxnormCodes(others)
                .build();
        // An empty answer only comes for NOT_FOUND, which this call never gives. It must not look like "no interaction"
        CheckInteractionsResponse answer = GrpcCalls.find(
                        stub, deadline, timed -> timed.checkInteractions(request), TerminologyUnavailableException::new)
                .orElseThrow(InteractionsUnknownException::new);
        if (answer.getUnknownCount() > 0) {
            throw new InteractionsUnknownException();
        }
        return answer.getInteractionsList().stream()
                .filter(found -> drug.equals(found.getRxnormCodeA()) || drug.equals(found.getRxnormCodeB()))
                .map(found -> read(found, drug))
                .toList();
    }

    private static Interaction read(DrugInteraction found, String drug) {
        Severity severity = severityOf(found);
        return drug.equals(found.getRxnormCodeA())
                ? new Interaction(
                        severity,
                        found.getEffect(),
                        found.getIngredientA(),
                        found.getRxnormCodeB(),
                        found.getIngredientB())
                : new Interaction(
                        severity,
                        found.getEffect(),
                        found.getIngredientB(),
                        found.getRxnormCodeA(),
                        found.getIngredientA());
    }

    private static Severity severityOf(DrugInteraction found) {
        return switch (found.getSeverity()) {
            case MAJOR -> Severity.MAJOR;
            case MODERATE -> Severity.MODERATE;
            // Something that this version doesn't know yet could be worse than all others, so it stops the prescription
            case CONTRAINDICATED, SEVERITY_UNSPECIFIED, UNRECOGNIZED -> Severity.CONTRAINDICATED;
        };
    }
}
