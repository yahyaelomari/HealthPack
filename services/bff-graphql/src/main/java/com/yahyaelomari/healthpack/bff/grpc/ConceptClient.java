package com.yahyaelomari.healthpack.bff.grpc;

import com.yahyaelomari.healthpack.bff.api.dto.Concept;
import com.yahyaelomari.healthpack.bff.api.dto.ConceptCategory;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.common.terminology.TerminologyUnavailableException;
import com.yahyaelomari.healthpack.proto.terminology.SearchConceptsRequest;
import com.yahyaelomari.healthpack.proto.terminology.SearchConceptsResponse;
import com.yahyaelomari.healthpack.proto.terminology.TerminologyServiceGrpc;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks terminology-service for codes by their name. CodeLookup in healthpack-common only finds a code that is known. */
@Component
public class ConceptClient {

    private static final int MOST_RESULTS = 20;

    private final TerminologyServiceGrpc.TerminologyServiceBlockingStub stub;
    private final Duration deadline;

    public ConceptClient(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.terminology.deadline}") Duration deadline) {
        this.stub = TerminologyServiceGrpc.newBlockingStub(channels.createChannel("terminology"));
        this.deadline = deadline;
    }

    /** @return the best match first */
    public List<Concept> search(ConceptCategory category, String text) {
        SearchConceptsRequest request = SearchConceptsRequest.newBuilder()
                .setCategory(categoryOf(category))
                .setText(text)
                .setLimit(MOST_RESULTS)
                .build();
        return GrpcCalls.find(
                        stub, deadline, timed -> timed.searchConcepts(request), TerminologyUnavailableException::new)
                .map(SearchConceptsResponse::getConceptsList)
                .orElse(List.of())
                .stream()
                .map(found -> new Concept(
                        found.getCode(),
                        found.getDisplay(),
                        category,
                        ProtoValues.orNull(found.hasUnit(), found.getUnit())))
                .toList();
    }

    private static com.yahyaelomari.healthpack.proto.terminology.ConceptCategory categoryOf(ConceptCategory category) {
        return switch (category) {
            case DIAGNOSIS -> com.yahyaelomari.healthpack.proto.terminology.ConceptCategory.DIAGNOSIS;
            case MEASUREMENT -> com.yahyaelomari.healthpack.proto.terminology.ConceptCategory.MEASUREMENT;
            case PANEL -> com.yahyaelomari.healthpack.proto.terminology.ConceptCategory.PANEL;
            case DRUG -> com.yahyaelomari.healthpack.proto.terminology.ConceptCategory.DRUG;
        };
    }
}
