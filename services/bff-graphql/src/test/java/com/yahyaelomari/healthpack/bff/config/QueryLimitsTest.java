package com.yahyaelomari.healthpack.bff.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.bff.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.bff.support.OtherServices;
import graphql.introspection.IntrospectionQuery;
import java.io.ByteArrayInputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** What a query may ask for, and what somebody learns who asks for something else. */
class QueryLimitsTest extends AbstractIntegrationTest {

    private static final String TOO_MUCH = "The query asks for too much: it costs more than 50000 points";

    @Test
    void aQueryThatGoesTooDeepIsRefused() {
        Answer answer = ask(
                practitioner(),
                "{ me { __typename } __schema { types { fields { type "
                        + "{ ofType { ofType { ofType { ofType { ofType { name } } } } } } } } } }");

        assertThat(answer.messages()).containsExactly("The query goes 10 fields deep, and 8 is the most");
        assertThat(OtherServices.calls()).isEmpty();
    }

    /** Fifty patients with everything are allowed, as PatientQueriesTest shows. A second fifty are not. */
    @Test
    void aLongListCostsMoreThanAShortOne() {
        String query = "query($ids: [ID!]!) { a: patients(ids: $ids) { ...Everything } "
                + "b: patients(ids: $ids) { ...Everything } } " + EVERYTHING;

        Answer few = ask(practitioner(), query, Map.of("ids", ids(10)));
        assertThat(few.errors()).isEmpty();
        OtherServices.reset();

        Answer many = ask(practitioner(), query, Map.of("ids", ids(50)));
        assertThat(many.messages()).containsExactly(TOO_MUCH);
        assertThat(OtherServices.calls()).isEmpty();
    }

    /** The IDs in the query itself count like those in a variable. */
    @Test
    void idsInTheQueryCountToo() {
        String ids = ids(50).stream().map(id -> '"' + id.toString() + '"').collect(Collectors.joining(","));
        String fifty = "patients(ids: [" + ids + "]) { ...Everything } ";

        assertThat(ask(practitioner(), "{ " + fifty + "} " + EVERYTHING).errors())
                .isEmpty();
        assertThat(ask(practitioner(), "{ " + fifty + "b: " + fifty + "} " + EVERYTHING)
                        .messages())
                .containsExactly(TOO_MUCH);
    }

    /** GraphQL allows one value where a list is wanted, and three dots without a type. Both have to be measured too. */
    @Test
    void unusualWaysToWriteAQueryAreMeasuredLikeAllOthers() {
        String one = UUID.randomUUID().toString();

        Answer answer = ask(practitioner(), "{ ... { patients(ids: \"" + one + "\") { ... { id } } } }");

        assertThat(answer.errors()).isEmpty();
        assertThat(answer.data("/patients/0/id").asString()).isEqualTo(one);
    }

    /** A fragment is measured once. Where it is used, it still counts with its full depth. */
    @Test
    void aFragmentIsAsDeepAsThePlaceWhereItIsUsed() {
        String query = "{ __type(name: \"Query\") { ...Deep } me { __typename } "
                + "__schema { types { ofType { ofType { ofType { ofType { ...Deep } } } } } } } "
                + "fragment Deep on __Type { fields { type { ofType { name } } } }";

        assertThat(ask(practitioner(), query).messages())
                .containsExactly("The query goes 10 fields deep, and 8 is the most");
    }

    /** Short, but each makes calls of its own to other services. */
    @Test
    void theSameSmallQuestionManyTimesIsRefused() {
        String query = IntStream.range(0, 60)
                .mapToObj(i -> "q" + i + ": me { patient { id } }")
                .collect(Collectors.joining(" ", "{ ", " }"));

        Answer answer = ask(practitioner(), query);

        assertThat(answer.messages()).containsExactly(TOO_MUCH);
        assertThat(OtherServices.calls()).isEmpty();
    }

    /** Written out, this has a number of fields with thirty digits. Whoever counts them one by one never comes back. */
    @Test
    void fragmentsInFragmentsAreCountedAndNotWrittenOut() {
        String fragments = IntStream.range(0, 100)
                .mapToObj(i -> "fragment F" + i + " on Me { ...F" + (i + 1) + " ... on Me { ...F" + (i + 1) + " } }")
                .collect(Collectors.joining(" "));

        Answer answer = ask(
                practitioner(),
                "{ me { ...F0 } } " + fragments + " fragment F100 on Me { patient { id } practitioner { id } }");

        assertThat(answer.messages()).containsExactly(TOO_MUCH);
        assertThat(OtherServices.calls()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource
    void aRequestThatIsTooLongIsNotEvenRead(BodyPublisher body) {
        Answer answer = send(request(practitioner()).POST(body).build());

        assertThat(answer.status()).isEqualTo(413);
        assertThat(answer.json().toString()).doesNotContain("Exception", "yahyaelomari", "springframework");
    }

    /** The second doesn't say how long it is. */
    static Stream<BodyPublisher> aRequestThatIsTooLongIsNotEvenRead() {
        byte[] body = "{\"query\": \"{ me { patient { id } } } #%s\"}"
                .formatted("x".repeat(20 * 1024))
                .getBytes(StandardCharsets.UTF_8);
        return Stream.of(
                HttpRequest.BodyPublishers.ofByteArray(body),
                HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body)));
    }

    /** In development a tool may read the schema, although its standard query is deeper than 8. */
    @Test
    void theSchemaCanBeReadInDevelopment() {
        Answer answer = ask(practitioner(), IntrospectionQuery.INTROSPECTION_QUERY);

        assertThat(answer.errors()).isEmpty();
        assertThat(answer.data("/__schema/queryType/name").asString()).isEqualTo("Query");
    }

    @Test
    void thePageToTryQueriesOnIsOff() {
        HttpRequest request = HttpRequest.newBuilder(address("/graphiql")).build();

        assertThat(send(request).status()).isEqualTo(404);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"query\": \"{ patient(id: {a: 1}) { id } }\"}",
                "{\"query\": \"{ concepts(category: NONE, text: \\\"ab\\\") { code } }\"}",
                "{\"query\": \"query($id: ID = [1]) { patient(id: $id) { id } }\"}",
                "{\"query\": \"query($id: ID!) { patient(id: $id) { id } }\", \"variables\": {\"id\": {\"a\": 1}}}",
                "{\"query\": \"query($id: ID!) { patient(id: $id) { id } }\"}",
                "{\"query\": \"{ patient(id: 1) { password } }\"}",
                "{\"query\": \"{ patient\"}",
                "{\"query\": 5}",
                "{\"query\": ",
                "[]"
            })
    void aWrongQueryIsRefusedWithoutAWordAboutTheInside(String body) {
        Answer answer = send(request(practitioner())
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build());

        assertThat(answer.json().path("errors").isEmpty() ? answer.status() : 400)
                .isEqualTo(400);
        assertThat(answer.json().toString())
                .doesNotContain("LinkedHashMap", "ArrayList", "Value{", "java", "Exception", "org.", "com.");
        assertThat(OtherServices.calls()).isEmpty();
    }

    @Test
    void aWrongValueIsFoundByItsPlace() {
        Answer answer = ask(practitioner(), "{ me { patient { id } }\n  patient(id: {a: 1}) { id } }");

        assertThat(answer.messages()).containsExactly("A value doesn't have the type that the schema wants here");
        assertThat(answer.json().at("/errors/0/locations/0/line").asInt()).isEqualTo(2);
    }

    private static List<UUID> ids(int count) {
        return Stream.generate(UUID::randomUUID).limit(count).toList();
    }
}
