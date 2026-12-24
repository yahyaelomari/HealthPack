package com.yahyaelomari.healthpack.bff.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.bff.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.bff.support.OtherServices;
import com.yahyaelomari.healthpack.proto.lab.BatchGetLatestValuesResponse;
import com.yahyaelomari.healthpack.proto.lab.LabValue;
import com.yahyaelomari.healthpack.proto.lab.PatientValues;
import io.grpc.Status;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** One service that is down takes its own fields away, and nothing else. */
class OutageTest extends AbstractIntegrationTest {

    private static final String PAGE = """
            query($id: ID!) { patient(id: $id) {
              lastName upcomingAppointments { id } timeline { id } labValues { code } prescriptions { id }
            } }""";

    private final UUID id = UUID.randomUUID();

    @ParameterizedTest
    @CsvSource({
        "BatchGetUpcomingAppointments, upcomingAppointments, scheduling",
        "BatchGetTimelines,            timeline,             clinical",
        "BatchGetLatestValues,         labValues,            lab",
        "BatchGetCurrentPrescriptions, prescriptions,        pharmacy"
    })
    void theFieldOfAServiceThatIsDownIsNullAndTheRestArrives(String method, String field, String service) {
        OtherServices.fail(method, Status.UNAVAILABLE.withDescription("10.0.0.7 refused"));

        Answer answer = ask(practitioner(), PAGE, Map.of("id", id));

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.errors()).containsExactly("patient." + field + " UNAVAILABLE");
        assertThat(answer.messages()).containsExactly("The " + service + " service is not available, try again later");
        assertThat(answer.data("/patient/lastName").asString()).isEqualTo("Jones");
        for (String other : List.of("upcomingAppointments", "timeline", "labValues", "prescriptions")) {
            assertThat(answer.data("/patient/" + other).isNull()).isEqualTo(other.equals(field));
        }
    }

    /** The deadline for clinical-service is one second in these tests. */
    @Test
    void aServiceThatNeverAnswersCountsAsDownAfterTheDeadline() throws Exception {
        CountDownLatch end = new CountDownLatch(1);
        OtherServices.trouble("BatchGetTimelines", () -> end.await(30, TimeUnit.SECONDS));
        long start = System.nanoTime();

        Answer answer = ask(practitioner(), PAGE, Map.of("id", id));

        end.countDown();
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
        assertThat(answer.errors()).containsExactly("patient.timeline UNAVAILABLE");
        assertThat(answer.data("/patient/labValues")).hasSize(1);
    }

    @Test
    void withoutPatientServiceThereIsNoRecordToShow() {
        OtherServices.fail("BatchGetPatients", Status.UNAVAILABLE);

        Answer answer = ask(
                practitioner(),
                "query($ids: [ID!]!) { patients(ids: $ids) { id } me { patient { id } } }",
                Map.of("ids", List.of(id)));

        assertThat(answer.errors()).containsExactly("patients UNAVAILABLE");
        assertThat(answer.data("/me").isNull()).isFalse();
    }

    @Test
    void anAppointmentIsThereWithoutTheNameOfThePractitioner() {
        OtherServices.fail("BatchGetPractitioners", Status.UNAVAILABLE);

        Answer answer = ask(
                practitioner(),
                "query($id: ID!) { patient(id: $id) { upcomingAppointments { startsAt practitioner { id } } } }",
                Map.of("id", id));

        assertThat(answer.errors()).containsExactly("patient.upcomingAppointments[0].practitioner UNAVAILABLE");
        assertThat(answer.data("/patient/upcomingAppointments/0/startsAt").asString())
                .isEqualTo("2099-01-12T09:00:00Z");
    }

    /** What went wrong is in the log. The caller only learns that it wasn't their fault. */
    @Test
    void aBugShowsNothingOfTheInside() {
        OtherServices.fail(
                "BatchGetLatestValues",
                Status.INTERNAL.withDescription("org.postgresql.util.PSQLException: SELECT * FROM lab_result"));

        Answer answer = ask(practitioner(), PAGE, Map.of("id", id));

        assertThat(answer.errors()).containsExactly("patient.labValues INTERNAL_ERROR");
        assertThat(answer.messages()).containsExactly("Something went wrong on our side");
        assertThat(answer.json().toString()).doesNotContain("PSQL", "SELECT", "StatusRuntimeException");
    }

    /** Without the flag nobody could tell that something is missing, and a dangerous value would look harmless. */
    @Test
    void aFlagThatTheSchemaDoesNotHaveIsAnErrorAndNotSilence() {
        OtherServices.answer(
                "BatchGetLatestValues",
                BatchGetLatestValuesResponse.newBuilder()
                        .addPatients(PatientValues.newBuilder()
                                .setPatientId(id.toString())
                                .addValues(LabValue.newBuilder()
                                        .setLabOrderId(id.toString())
                                        .setValue("9.9")
                                        .setFlag("LETHAL")))
                        .build());

        Answer answer = ask(
                practitioner(), "query($id: ID!) { patient(id: $id) { labValues { value flag } } }", Map.of("id", id));

        assertThat(answer.json().path("errors")).hasSize(1);
        assertThat(answer.data("/patient/labValues/0/value").asString()).isEqualTo("9.9");
        assertThat(answer.data("/patient/labValues/0/flag").isNull()).isTrue();
        assertThat(answer.messages()).noneMatch(message -> message.contains("java") || message.contains("graphql."));
    }
}
