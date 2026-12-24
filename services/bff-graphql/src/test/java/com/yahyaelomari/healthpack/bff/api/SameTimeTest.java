package com.yahyaelomari.healthpack.bff.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.bff.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.bff.support.OtherServices;
import com.yahyaelomari.healthpack.bff.support.OtherServices.Call;
import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import java.net.http.HttpRequest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import org.springframework.test.context.TestPropertySource;

/** Fields load on several threads. Each of them has to know whose request it works for. */
@AutoConfigureTracing
@TestPropertySource(properties = "management.tracing.export.otlp.enabled=false") // nothing is sent to a collector
class SameTimeTest extends AbstractIntegrationTest {

    private static final String TRACE = "4bf92f3577b34da6a3ce929d0e0e4736";

    private final UUID id = UUID.randomUUID();

    /** Each of the five calls waits until all five are there. One after the other, they would wait forever. */
    @Test
    void theFieldsLoadAtTheSameTimeAndKeepTheCorrelationIdAndTheTrace() {
        List<String> together = List.of(
                "BatchGetUpcomingAppointments",
                "BatchGetTimelines",
                "BatchGetLatestValues",
                "BatchGetCurrentPrescriptions",
                "BatchGetPractitioners");
        CyclicBarrier allThere = new CyclicBarrier(together.size());
        together.forEach(method -> OtherServices.trouble(method, () -> allThere.await(5, TimeUnit.SECONDS)));
        OtherServices.link("dana", null, OtherServices.DOCTOR);
        String query = """
                query($id: ID!) {
                  me { practitioner { fullName } }
                  patient(id: $id) {
                    upcomingAppointments { id } timeline { id } labValues { code } prescriptions { id }
                  }
                }""";

        Answer answer = send(request(login("dana", "PRACTITIONER"))
                .header(CorrelationId.HEADER, "same-time-test")
                .header("traceparent", "00-" + TRACE + "-00f067aa0ba902b7-01")
                .POST(HttpRequest.BodyPublishers.ofString(
                        JSON.writeValueAsString(Map.of("query", query, "variables", Map.of("id", id)))))
                .build());

        assertThat(answer.errors()).isEmpty();
        assertThat(answer.correlationId()).isEqualTo("same-time-test");
        assertThat(OtherServices.methods()).containsAll(together).hasSize(together.size() + 2);
        assertThat(OtherServices.calls()).extracting(Call::correlationId).containsOnly("same-time-test");
        assertThat(OtherServices.calls())
                .extracting(Call::trace)
                .allSatisfy(trace -> assertThat(trace).contains(TRACE));
    }

    @Test
    void manyPeopleAtOnceEachSeeTheirOwnRecord() {
        List<UUID> owners =
                IntStream.range(0, 40).mapToObj(_ -> UUID.randomUUID()).toList();

        List<CompletableFuture<Answer>> answers = owners.stream()
                .map(own -> {
                    String login = patient(own);
                    return CompletableFuture.supplyAsync(
                            () -> ask(login, "{ me { patient { id timeline { id } } } }"),
                            task -> Thread.ofVirtual().start(task));
                })
                .toList();

        assertThat(answers)
                .extracting(answer -> answer.join().data("/me/patient/id").asString())
                .containsExactlyElementsOf(owners.stream().map(UUID::toString).toList());
        assertThat(OtherServices.calls())
                .filteredOn(call -> call.request() instanceof ResolveSubjectRequest)
                .hasSize(40)
                .extracting(Call::correlationId)
                .doesNotHaveDuplicates();
    }
}
