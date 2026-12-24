package com.yahyaelomari.healthpack.bff.api;

import static com.yahyaelomari.healthpack.bff.support.EventStream.COMMENT;
import static com.yahyaelomari.healthpack.bff.support.EventStream.COMPLETE;
import static com.yahyaelomari.healthpack.bff.support.EventStream.END;
import static com.yahyaelomari.healthpack.bff.support.EventStream.next;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.yahyaelomari.healthpack.bff.live.RecordChanges;
import com.yahyaelomari.healthpack.bff.live.RecordPart;
import com.yahyaelomari.healthpack.bff.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.bff.support.Broker;
import com.yahyaelomari.healthpack.bff.support.EventStream;
import com.yahyaelomari.healthpack.bff.support.OtherServices;
import io.grpc.Status;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.kafka.KafkaContainer;

/** From a real Kafka to an open page, over HTTP. */
@TestPropertySource(
        properties = {
            "spring.kafka.listener.auto-startup=true",
            "healthpack.live.look-every=500ms",
            "healthpack.live.timeline-delay=300ms",
            "healthpack.live.keep-alive=300ms",
            "server.tomcat.connection-timeout=2s", // how long it waits for a browser that doesn't read
        })
@DirtiesContext // otherwise it goes on reading next to the tests that follow
@ExtendWith(OutputCaptureExtension.class)
class LiveRecordTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = Broker.KAFKA;

    private final UUID id = UUID.randomUUID();

    @Autowired
    private MeterRegistry meters;

    @Autowired
    private RecordChanges changes;

    @Autowired
    private Environment environment;

    @BeforeEach
    void kafkaIsThere() {
        await().atMost(Duration.ofSeconds(30))
                .until(() -> gauge("healthpack.live.partitions") == Broker.TOPICS.size() * Broker.PARTITIONS);
        await().atMost(Duration.ofSeconds(10)).until(() -> gauge("healthpack.live.pages") == 0);
    }

    @Test
    void aFinishedLabReportReachesThePageOfThePatient() {
        try (EventStream page = listen(patient(id), id)) {
            assertThat(page.response().statusCode()).isEqualTo(200);
            assertThat(page.response().headers().firstValue("Content-Type")).hasValue("text/event-stream");
            assertThat(page.nextRaw()).isEqualTo(COMMENT);
            assertThat(page.nextRaw()).isEqualTo("event:next\ndata:{\"data\":{\"recordChanged\":\"LISTENING\"}}\n\n");
            awaitPages(1);

            Broker.publish("lab-orders", "lab-result.finalized", id);

            assertThat(page.next(2))
                    .containsExactly(
                            "event:next\ndata:{\"data\":{\"recordChanged\":\"LAB_VALUES\"}}\n\n",
                            "event:next\ndata:{\"data\":{\"recordChanged\":\"TIMELINE\"}}\n\n");
        }
    }

    @ParameterizedTest
    @CsvSource({
        "appointments,  appointment.moved,     APPOINTMENTS",
        "encounters,    condition.diagnosed,   TIMELINE",
        "prescriptions, prescription.dispensed, PRESCRIPTIONS"
    })
    void everyTopicIsHeard(String topic, String type, String part) throws Exception {
        try (EventStream page = accepted(practitioner(), id);
                EventStream ofAnotherPatient = accepted(practitioner(), UUID.randomUUID())) {
            awaitPages(2);

            Broker.publish(topic, type, id);

            assertThat(page.next()).isEqualTo(next(part));
            assertThat(ofAnotherPatient.during(300)).isEmpty();
        }
    }

    @Test
    void whatCannotBeReadHoldsUpNothingAndIsNotLogged(CapturedOutput log) {
        try (EventStream page = accepted(practitioner(), id)) {
            awaitPages(1);

            Broker.send("healthpack.encounters", "potassium 6.9");
            Broker.send("healthpack.encounters", null);
            Broker.send("healthpack.encounters", "[]");
            Broker.send(
                    "healthpack.encounters",
                    Broker.example("encounter.started", id).replace("patientId", "Mrs Jones"));
            Broker.publish("lab-orders", "lab-order.placed", id);
            Broker.publish("encounters", "encounter.started", id);

            assertThat(page.next()).isEqualTo(next("TIMELINE"));
            assertThat(log).contains("is skipped: it has no patientId").doesNotContain("potassium 6.9", "Mrs Jones");
        }
    }

    // ── Who may listen ───────────────────────────────────────────────────────────────────────────────────────────

    @ParameterizedTest
    @CsvSource({
        "PRACTITIONER,         other",
        "PATIENT,              own",
        "ADMIN.PATIENT,        own",
        "PRACTITIONER.PATIENT, other"
    })
    void whoeverSeesTheClinicalPartHearsOfIt(String roles, String record) {
        String login = loginWith(roles, record.equals("own") ? id : UUID.randomUUID());
        try (EventStream page = accepted(login, id)) {
            awaitPages(1);

            changes.changed(id, RecordPart.LAB_VALUES);

            assertThat(page.next()).isEqualTo(next("LAB_VALUES"));
        }
    }

    @ParameterizedTest
    @CsvSource({
        "PATIENT,            NOT_FOUND",
        "ADMIN,              FORBIDDEN",
        "PHARMACIST,         FORBIDDEN",
        "ADMIN.PATIENT,      FORBIDDEN",
        "PHARMACIST.PATIENT, FORBIDDEN"
    })
    void nobodyElseHearsAnything(String roles, String reason) {
        try (EventStream page = listen(loginWith(roles, UUID.randomUUID()), id)) {
            assertRefused(page, reason);
        }
    }

    @Test
    void aPatientWhoDoesNotExistIsNotFound() {
        try (EventStream page = listen(practitioner(), OtherServices.nobody())) {
            assertRefused(page, "NOT_FOUND");
        }
    }

    /** Byte for byte, because the web app's server reads it (web/src/lib/record-changes.ts). */
    @Test
    void aRefusalIsOneEventWithTheReason() {
        OtherServices.fail("BatchGetPatients", Status.UNAVAILABLE);

        try (EventStream page = listen(practitioner(), id)) {
            assertThat(page.next()).isEqualTo("""
                            event:next
                            data:{"errors":[{"message":"The patient service is not available, try again later",\
                            "locations":[],"extensions":{"classification":"UNAVAILABLE"}}]}

                            """);
            assertThat(page.next()).isEqualTo("event:complete\ndata:\n\n");
        }
    }

    @Test
    void anIdThatIsNoneIsABadRequest() {
        try (EventStream page = listen(practitioner(), "P-2026-000123")) {
            assertRefused(page, "BAD_REQUEST");
        }
    }

    /** The browser tries again then, so it has to be able to tell this from the others. */
    @ParameterizedTest
    @CsvSource({"ResolveSubject, PATIENT", "BatchGetPatients, PRACTITIONER"})
    void aServiceThatIsDownIsNoRefusal(String method, String role) {
        String login = loginWith(role, id);
        OtherServices.fail(method, Status.UNAVAILABLE);

        try (EventStream page = listen(login, id)) {
            assertRefused(page, "UNAVAILABLE");
        }
    }

    // ── How long ─────────────────────────────────────────────────────────────────────────────────────────────────

    /** The gateway waits ten seconds for the first byte, and the check may need several calls. */
    @Test
    void theFirstByteDoesNotWaitForTheCheck() throws Exception {
        CountDownLatch checked = new CountDownLatch(1);
        String login = patient(id);
        OtherServices.trouble("ResolveSubject", () -> checked.await(30, TimeUnit.SECONDS));

        try (EventStream page = listen(login, id)) {
            assertThat(page.nextRaw()).isEqualTo(COMMENT);
            assertThat(gauge("healthpack.live.pages")).isZero();

            checked.countDown();

            assertThat(page.next()).isEqualTo(next("LISTENING"));
            awaitPages(1);
        }
    }

    @Test
    void commentsKeepAQuietConnectionOpen() {
        try (EventStream page = accepted(practitioner(), id)) {
            for (int i = 0; i < 4; i++) {
                assertThat(page.nextRaw()).isEqualTo(COMMENT);
            }
        }
    }

    @Test
    void theStreamEndsInOrderWhenTheTokenDoes() {
        Instant end = Instant.now().plusSeconds(2);
        try (EventStream page = accepted(until(end, practitioner()), id)) {
            awaitPages(1);

            assertThat(page.next()).isEqualTo(COMPLETE);
            assertThat(page.nextRaw()).isEqualTo(END);
            assertThat(Instant.now()).isBetween(end, end.plusSeconds(3));
            awaitPages(0);
        }
        try (EventStream again = listen(practitioner(), id)) {
            assertThat(again.next()).isEqualTo(next("LISTENING"));
        }
    }

    @Test
    void theSixthPageOfALoginEndsTheOldest() {
        List<EventStream> pages = new ArrayList<>();
        try {
            for (int open = 1; open <= 5; open++) {
                pages.add(accepted(practitioner(), id));
                awaitPages(open); // so that everybody knows which is the oldest
            }
            pages.add(accepted(practitioner(), id));

            assertThat(pages.getFirst().next()).isEqualTo(COMPLETE);
            awaitPages(5);
            changes.changed(id, RecordPart.TIMELINE);
            assertThat(pages.subList(1, 6))
                    .allSatisfy(page -> assertThat(page.next()).isEqualTo(next("TIMELINE")));
        } finally {
            pages.forEach(EventStream::close);
        }
    }

    @Test
    void nothingIsHeldForABrowserThatIsGone() {
        EventStream page = accepted(practitioner(), id);
        awaitPages(1);
        assertThat(activeRequests()).isEqualTo(1);

        page.close();

        awaitPages(0);
        await().atMost(Duration.ofSeconds(10)).until(() -> activeRequests() == 0);
    }

    /** It is connected and never reads. When the network can hold no more, only its own thread waits. */
    @Test
    void aPageThatDoesNotReadHoldsUpNobodyAndIsLetGo() throws Exception {
        HttpRequest request = listenRequest(address("/graphql"), login("stuck", "PRACTITIONER"), id);
        try (EventStream healthy = accepted(practitioner(), id);
                InputStream neverRead = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream())
                        .body()) {
            awaitPages(2);

            Instant limit = Instant.now().plusSeconds(60);
            while (gauge("healthpack.live.pages") == 2 && Instant.now().isBefore(limit)) {
                for (int i = 0; i < 1000; i++) {
                    changes.changed(id, RecordPart.TIMELINE);
                }
                assertThat(healthy.next()).isEqualTo(next("TIMELINE"));
            }

            assertThat(gauge("healthpack.live.pages")).isEqualTo(1);
            assertThat(neverRead.available()).isPositive(); // it was ended by the server, with news still waiting here
            changes.changed(id, RecordPart.PRESCRIPTIONS);
            String heard = healthy.next();
            while (heard.equals(next("TIMELINE"))) {
                heard = healthy.next();
            }
            assertThat(heard).isEqualTo(next("PRESCRIPTIONS"));
        }
    }

    // ── More than one copy ───────────────────────────────────────────────────────────────────────────────────────

    /** Two whole copies of the service. Kafka tells both, and one that stops says goodbye to its pages first. */
    @Test
    void everyCopyTellsItsOwnPagesAndEndsThemInOrderWhenItStops() {
        try (ConfigurableApplicationContext second = anotherCopy();
                EventStream here = accepted(practitioner(), id);
                EventStream there = EventStream.open(HTTP, listenRequest(addressOf(second), practitioner(), id))) {
            MeterRegistry metersThere = second.getBean(MeterRegistry.class);
            await().atMost(Duration.ofSeconds(10))
                    .until(() ->
                            metersThere.get("healthpack.live.pages").gauge().value() == 1);
            awaitPages(1);

            assertThat(there.next()).isEqualTo(next("LISTENING"));

            Broker.publish("prescriptions", "prescription.issued", id);

            assertThat(here.next()).isEqualTo(next("PRESCRIPTIONS"));
            assertThat(there.next()).isEqualTo(next("PRESCRIPTIONS"));

            Instant stopped = Instant.now();
            second.close();

            assertThat(Duration.between(stopped, Instant.now())).isLessThan(Duration.ofSeconds(8));
            assertThat(there.next()).isEqualTo(COMPLETE);
            assertThat(there.nextRaw()).isEqualTo(END);
            changes.changed(id, RecordPart.TIMELINE);
            assertThat(here.next()).isEqualTo(next("TIMELINE"));
        }
    }

    // ── Asked in another way ─────────────────────────────────────────────────────────────────────────────────────

    @Test
    void aSubscriptionNeedsAStream() {
        Answer answer =
                ask(practitioner(), "subscription($id: ID!) { recordChanged(patientId: $id) }", Map.of("id", id));

        assertThat(answer.errors()).containsExactly(" BAD_REQUEST");
        assertThat(answer.messages()).containsExactly("A subscription needs the header Accept: text/event-stream");
        assertThat(gauge("healthpack.live.pages")).isZero();
    }

    @Test
    void aQueryOverAStreamGetsItsAnswerAsTheOnlyEvent() {
        HttpRequest query = HttpRequest.newBuilder(address("/graphql"))
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .header("Authorization", "Bearer " + practitioner())
                .POST(HttpRequest.BodyPublishers.ofString("{\"query\":\"{ __typename }\"}"))
                .build();
        try (EventStream page = EventStream.open(HTTP, query)) {
            assertThat(page.next(2))
                    .containsExactly("event:next\ndata:{\"data\":{\"__typename\":\"Query\"}}\n\n", COMPLETE);
        }
    }

    @Test
    void aMistakeInTheRequestIsNamed() {
        HttpRequest mistake = HttpRequest.newBuilder(address("/graphql"))
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .header("Authorization", "Bearer " + practitioner())
                .POST(HttpRequest.BodyPublishers.ofString("{\"query\":\"subscription { everything }\"}"))
                .build();
        try (EventStream page = EventStream.open(HTTP, mistake)) {
            assertThat(page.next()).contains("everything").contains("ValidationError");
            assertThat(page.next()).isEqualTo(COMPLETE);
        }
    }

    private EventStream accepted(String login, UUID patientId) {
        EventStream page = listen(login, patientId);
        assertThat(page.next()).isEqualTo(next("LISTENING"));
        return page;
    }

    /** The error is all they get, so no LISTENING before or after it. */
    private void assertRefused(EventStream page, String reason) {
        String event = page.next();
        assertThat(event).startsWith("event:next\ndata:{");
        assertThat(JSON.readTree(event.substring("event:next\ndata:".length()))
                        .at("/errors/0/extensions/classification")
                        .asString())
                .isEqualTo(reason);
        assertThat(page.next(1)).containsExactly(COMPLETE);
        assertThat(page.nextRaw()).isEqualTo(END);
        assertThat(gauge("healthpack.live.pages")).isZero();
    }

    private static String loginWith(String roles, UUID own) {
        String subject = UUID.randomUUID().toString();
        OtherServices.link(subject, own, null);
        return login(subject, roles.split("\\."));
    }

    /** With the settings of this one, and its own port. */
    private ConfigurableApplicationContext anotherCopy() {
        List<String> settings = new ArrayList<>(List.of(
                "--server.port=0",
                // Otherwise it spends its last seconds looking for Grafana
                "--management.tracing.export.otlp.enabled=false",
                "--management.otlp.metrics.export.enabled=false"));
        for (String same : List.of(
                "spring.autoconfigure.exclude",
                "spring.kafka.listener.auto-startup",
                "healthpack.live.look-every",
                "healthpack.live.keep-alive",
                "spring.grpc.client.channel.identity.target",
                "spring.grpc.client.channel.patient.target")) {
            settings.add("--" + same + "=" + environment.getProperty(same));
        }
        settings.add("--spring.kafka.bootstrap-servers=" + KAFKA.getBootstrapServers());
        ConfigurableApplicationContext copy = startAnother(settings);
        MeterRegistry metersThere = copy.getBean(MeterRegistry.class);
        await().atMost(Duration.ofSeconds(30))
                .until(() ->
                        metersThere.get("healthpack.live.partitions").gauge().value() > 0);
        return copy;
    }

    private static URI addressOf(ConfigurableApplicationContext copy) {
        int port = ((WebServerApplicationContext) copy).getWebServer().getPort();
        return URI.create("http://localhost:" + port + "/graphql");
    }

    private void awaitPages(int count) {
        await().atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofMillis(20))
                .until(() -> gauge("healthpack.live.pages") == count);
    }

    private double gauge(String name) {
        return meters.get(name).gauge().value();
    }

    private int activeRequests() {
        return meters.find("http.server.requests.active").longTaskTimers().stream()
                .mapToInt(timer -> timer.activeTasks())
                .sum();
    }
}
