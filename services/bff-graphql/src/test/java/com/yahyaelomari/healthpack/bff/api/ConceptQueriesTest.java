package com.yahyaelomari.healthpack.bff.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.bff.api.dto.ConceptCategory;
import com.yahyaelomari.healthpack.bff.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.bff.support.OtherServices;
import com.yahyaelomari.healthpack.bff.support.OtherServices.Call;
import com.yahyaelomari.healthpack.proto.terminology.SearchConceptsRequest;
import io.grpc.Status;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class ConceptQueriesTest extends AbstractIntegrationTest {

    private static final String SEARCH = """
            query($category: ConceptCategory!, $text: String!) {
              concepts(category: $category, text: $text) { code display category unit }
            }""";

    @ParameterizedTest
    @EnumSource
    void aPractitionerFindsCodesOfEachCategory(ConceptCategory category) {
        Answer answer = search(practitioner(), category.name(), "  body ");

        assertThat(answer.json()).isEqualTo(JSON.readTree("""
                {"data": {"concepts": [
                  {"code": "29463-7", "display": "Body weight", "category": "%s", "unit": "kg"},
                  {"code": "8302-2", "display": "Body height", "category": "%1$s", "unit": null}
                ]}}""".formatted(category)));
        assertThat(OtherServices.calls())
                .extracting(Call::request)
                .containsExactly(SearchConceptsRequest.newBuilder()
                        .setCategory(
                                com.yahyaelomari.healthpack.proto.terminology.ConceptCategory.valueOf(category.name()))
                        .setText("body")
                        .setLimit(20)
                        .build());
    }

    /** A laboratory can be asked for a panel or for a single value, and whoever searches doesn't know which it is. */
    @Test
    void aSearchForALabTestAsksForBothKindsInOneQuery() {
        String query = """
                query($text: String!) {
                  panels: concepts(category: PANEL, text: $text) { code category }
                  single: concepts(category: MEASUREMENT, text: $text) { code category }
                }""";

        Answer answer = ask(practitioner(), query, Map.of("text", "body"));

        assertThat(answer.errors()).isEmpty();
        assertThat(answer.data("/panels/0/category").asString()).isEqualTo("PANEL");
        assertThat(answer.data("/single/0/category").asString()).isEqualTo("MEASUREMENT");

        OtherServices.fail("SearchConcepts", Status.UNAVAILABLE);
        assertThat(ask(practitioner(), query, Map.of("text", "body")).errors()).contains("panels UNAVAILABLE");
    }

    @ParameterizedTest
    @MethodSource
    void aTextThatNoSearchCanUseIsRefused(String text) {
        Answer answer = search(practitioner(), "DRUG", text);

        assertThat(answer.errors()).containsExactly("concepts BAD_REQUEST");
        assertThat(answer.messages()).containsExactly("Search with 2 to 100 characters");
        assertThat(OtherServices.calls()).isEmpty();
    }

    static Stream<String> aTextThatNoSearchCanUseIsRefused() {
        return Stream.of("", "   ", " a ", "a".repeat(101), "as\u0000pirin");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "ADMIN", "PHARMACIST"})
    void nobodyElseSearches(String role) {
        Answer answer = search(login("somebody", role), "DRUG", "aspirin");

        assertThat(answer.errors()).containsExactly("concepts FORBIDDEN");
        assertThat(OtherServices.calls()).isEmpty();
    }

    @Test
    void withoutTerminologyServiceNobodyCanTell() {
        OtherServices.fail("SearchConcepts", Status.UNAVAILABLE);

        Answer answer = search(practitioner(), "DRUG", "aspirin");

        assertThat(answer.errors()).containsExactly("concepts UNAVAILABLE");
        assertThat(answer.data("").isNull()).isTrue();
    }

    private Answer search(String login, String category, String text) {
        return ask(login, SEARCH, Map.of("category", category, "text", text));
    }
}
