package com.yahyaelomari.healthpack.common.terminology;

import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.terminology.Code;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import com.yahyaelomari.healthpack.proto.terminology.ConceptInfo;
import com.yahyaelomari.healthpack.proto.terminology.LookUpConceptsRequest;
import com.yahyaelomari.healthpack.proto.terminology.LookUpConceptsResponse;
import com.yahyaelomari.healthpack.proto.terminology.TerminologyServiceGrpc;
import com.yahyaelomari.healthpack.proto.terminology.TerminologyServiceGrpc.TerminologyServiceBlockingStub;
import com.yahyaelomari.healthpack.proto.terminology.Vocabulary;
import io.grpc.Channel;
import java.time.Duration;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Asks terminology-service what a code means, before it is stored. Call it before a transaction starts, so that a slow
 * answer doesn't hold a database connection.
 */
public class CodeLookup {

    private static final Map<ConceptCategory, Vocabulary> VOCABULARIES = Map.of(
            ConceptCategory.DIAGNOSIS, Vocabulary.ICD10CM,
            ConceptCategory.MEASUREMENT, Vocabulary.LOINC,
            ConceptCategory.PANEL, Vocabulary.LOINC,
            ConceptCategory.DRUG, Vocabulary.RXNORM,
            ConceptCategory.INGREDIENT, Vocabulary.RXNORM);

    private final TerminologyServiceBlockingStub stub;
    private final Duration deadline;

    CodeLookup(Channel channel, Duration deadline) {
        this.stub = TerminologyServiceGrpc.newBlockingStub(channel);
        this.deadline = deadline;
    }

    /**
     * @throws UnknownCodeException when a new record must not use this code: it doesn't exist, was withdrawn, or
     *     means something else, such as a drug where a diagnosis belongs
     * @throws TerminologyUnavailableException when nobody can tell at the moment
     */
    public CodedConcept require(ConceptCategory category, String code) {
        return require(EnumSet.of(category), code);
    }

    /** @param categories what the code may be. All of them are in the same vocabulary */
    public CodedConcept require(Set<ConceptCategory> categories, String code) {
        CodedConcept concept = find(categories, List.of(code)).get(code);
        if (concept == null) {
            throw new UnknownCodeException(categories, code);
        }
        return concept;
    }

    /** @return those that a new record may use, by code. The others are left out */
    public Map<String, CodedConcept> find(Set<ConceptCategory> categories, Collection<String> codes) {
        Vocabulary vocabulary = VOCABULARIES.get(categories.iterator().next());
        LookUpConceptsRequest request = LookUpConceptsRequest.newBuilder()
                .addAllCodes(codes.stream()
                        .map(code -> Code.newBuilder()
                                .setVocabulary(vocabulary)
                                .setCode(code)
                                .build())
                        .toList())
                .build();
        return GrpcCalls.find(
                        stub, deadline, timed -> timed.lookUpConcepts(request), TerminologyUnavailableException::new)
                .map(LookUpConceptsResponse::getConceptsList)
                .orElse(List.of())
                .stream()
                .filter(concept -> concept.getActive() && categories.contains(concept.getCategory()))
                .collect(Collectors.toMap(ConceptInfo::getCode, CodeLookup::read));
    }

    private static CodedConcept read(ConceptInfo concept) {
        return new CodedConcept(concept.getCode(), concept.getDisplay(), concept.hasUnit() ? concept.getUnit() : null);
    }
}
