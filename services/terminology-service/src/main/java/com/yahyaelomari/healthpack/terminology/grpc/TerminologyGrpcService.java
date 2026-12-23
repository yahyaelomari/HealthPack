package com.yahyaelomari.healthpack.terminology.grpc;

import com.yahyaelomari.healthpack.proto.terminology.Code;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import com.yahyaelomari.healthpack.proto.terminology.ConceptInfo;
import com.yahyaelomari.healthpack.proto.terminology.LookUpConceptsRequest;
import com.yahyaelomari.healthpack.proto.terminology.LookUpConceptsResponse;
import com.yahyaelomari.healthpack.proto.terminology.SearchConceptsRequest;
import com.yahyaelomari.healthpack.proto.terminology.SearchConceptsResponse;
import com.yahyaelomari.healthpack.proto.terminology.TerminologyServiceGrpc;
import com.yahyaelomari.healthpack.proto.terminology.Vocabulary;
import com.yahyaelomari.healthpack.terminology.domain.Category;
import com.yahyaelomari.healthpack.terminology.domain.CodeRef;
import com.yahyaelomari.healthpack.terminology.domain.CodeSystem;
import com.yahyaelomari.healthpack.terminology.domain.Concept;
import com.yahyaelomari.healthpack.terminology.domain.SearchText;
import com.yahyaelomari.healthpack.terminology.service.ConceptService;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.SequencedSet;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.grpc.server.service.GrpcService;

/** terminology.proto describes what each call answers. Only a HealthPack service gets in. */
@GrpcService
@RequiredArgsConstructor
public class TerminologyGrpcService extends TerminologyServiceGrpc.TerminologyServiceImplBase {

    private static final int MOST_CODES = 100;
    private static final int MOST_RESULTS = 50;
    private static final int USUAL_RESULTS = 20;

    private final ConceptService concepts;

    @Override
    public void lookUpConcepts(LookUpConceptsRequest request, StreamObserver<LookUpConceptsResponse> answer) {
        answer(answer, () -> {
            require(request.getCodesCount() <= MOST_CODES, "at most " + MOST_CODES + " codes per call");
            SequencedSet<CodeRef> codes = new LinkedHashSet<>();
            request.getCodesList().forEach(code -> codes.add(codeOf(code)));

            Map<CodeRef, Concept> found = concepts.find(codes);
            LookUpConceptsResponse.Builder response = LookUpConceptsResponse.newBuilder();
            for (CodeRef code : codes) {
                Concept concept = found.get(code);
                if (concept == null) {
                    response.addUnknown(message(code));
                } else {
                    response.addConcepts(message(concept));
                }
            }
            return response.build();
        });
    }

    @Override
    public void searchConcepts(SearchConceptsRequest request, StreamObserver<SearchConceptsResponse> answer) {
        answer(answer, () -> {
            require(request.getLimit() >= 0 && request.getLimit() <= MOST_RESULTS, "limit is 1 to " + MOST_RESULTS);
            int limit = request.getLimit() == 0 ? USUAL_RESULTS : request.getLimit();
            SearchConceptsResponse.Builder response = SearchConceptsResponse.newBuilder();
            concepts.search(categoryOf(request.getCategory()), new SearchText(request.getText()), limit)
                    .forEach(concept -> response.addConcepts(message(concept)));
            return response.build();
        });
    }

    private static <T> void answer(StreamObserver<T> answer, Supplier<T> work) {
        T response;
        try {
            response = work.get();
        } catch (StatusRuntimeException refused) {
            answer.onError(refused);
            return;
        }
        answer.onNext(response);
        answer.onCompleted();
    }

    private static void require(boolean condition, String rule) {
        if (!condition) {
            throw invalid(rule);
        }
    }

    // The names of the vocabularies and categories are the same on both sides. TerminologyGrpcServiceTest checks that.

    private static CodeRef codeOf(Code code) {
        return switch (code.getVocabulary()) {
            case VOCABULARY_UNSPECIFIED, UNRECOGNIZED -> throw invalid("a code needs a vocabulary");
            case ICD10CM, LOINC, RXNORM ->
                new CodeRef(CodeSystem.valueOf(code.getVocabulary().name()), code.getCode());
        };
    }

    private static Category categoryOf(ConceptCategory category) {
        return switch (category) {
            case CONCEPT_CATEGORY_UNSPECIFIED, UNRECOGNIZED -> throw invalid("a search needs a category");
            case DIAGNOSIS, MEASUREMENT, PANEL, DRUG, INGREDIENT -> Category.valueOf(category.name());
        };
    }

    private static Code message(CodeRef code) {
        return Code.newBuilder()
                .setVocabulary(Vocabulary.valueOf(code.system().name()))
                .setCode(code.code())
                .build();
    }

    private static ConceptInfo message(Concept concept) {
        ConceptInfo.Builder message = ConceptInfo.newBuilder()
                .setVocabulary(Vocabulary.valueOf(concept.system().name()))
                .setCode(concept.code())
                .setCategory(ConceptCategory.valueOf(concept.category().name()))
                .setDisplay(concept.display())
                .setActive(concept.active());
        if (concept.unit() != null) {
            message.setUnit(concept.unit());
        }
        return message.build();
    }

    private static StatusRuntimeException invalid(String rule) {
        return Status.INVALID_ARGUMENT.withDescription(rule).asRuntimeException();
    }
}
