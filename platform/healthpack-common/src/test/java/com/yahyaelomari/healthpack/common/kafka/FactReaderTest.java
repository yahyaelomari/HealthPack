package com.yahyaelomari.healthpack.common.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class FactReaderTest {

    private static final String BOOKED = """
            {"specversion":"1.0","id":"eeeeeeee-0000-4000-8000-000000000001","source":"scheduling-service",\
            "type":"appointment.booked","subject":"dddddddd-0000-4000-8000-000000000001","time":"2099-01-05T09:00:00Z",\
            "correlationid":"web-app-0001","data":{"patientId":"bbbbbbbb-0000-4000-8000-000000000001"}}""";

    private final FactReader reader = new FactReader();
    private final List<Fact> handled = new ArrayList<>();

    @Test
    void aFactIsHandledUnderTheCorrelationIdOfTheRequestThatCausedIt() {
        List<String> correlationIds = new ArrayList<>();

        reader.read(message(BOOKED), "appointment.booked", fact -> {
            handled.add(fact);
            correlationIds.add(CorrelationId.current());
        });

        Fact fact = handled.getFirst();
        assertThat(fact.id()).hasToString("eeeeeeee-0000-4000-8000-000000000001");
        assertThat(fact.subject()).hasToString("dddddddd-0000-4000-8000-000000000001");
        assertThat(fact.time()).isEqualTo(Instant.parse("2099-01-05T09:00:00Z"));
        assertThat(fact.idOf("patientId")).isEqualTo(UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001"));
        assertThat(correlationIds).containsExactly("web-app-0001");
        assertThat(CorrelationId.current()).isNull();
    }

    @Test
    void aFactOfAScheduledJobHasNoRequest() {
        reader.read(message(BOOKED.replace("correlationid", "other")), "appointment.booked", handled::add);

        assertThat(handled.getFirst().correlationId()).isNull();
    }

    @Test
    void factsOfOtherTypesArePassedOver(CapturedOutput log) {
        reader.read(message(BOOKED), "appointment.cancelled", handled::add);

        assertThat(handled).isEmpty();
        assertThat(log).doesNotContain("skipped");
    }

    @ParameterizedTest
    @CsvSource({
        "{,                                    secret, it is not JSON",
        "eeeeeeee-0000-4000-8000-000000000001, secret, id is no ID",
        "2099-01-05T09:00:00Z,                 secret, time is no time",
        "\"subject\",                          secret, it is not JSON",
        "subject,                              secret, it has no subject",
        "patientId,                            secret, it has no patientId",
    })
    void whatCannotBeReadIsSkippedAndNotQuoted(String part, String instead, String problem, CapturedOutput log) {
        reader.read(message(BOOKED.replace(part, instead)), "appointment.booked", fact -> {
            fact.idOf("patientId");
            handled.add(fact);
        });

        assertThat(handled).isEmpty();
        assertThat(log)
                .contains("Message 7 in partition 2 of healthpack.appointments is skipped: " + problem)
                .doesNotContain("secret");
    }

    @Test
    void anEmptyMessageIsSkipped(CapturedOutput log) {
        reader.read(message(null), "appointment.booked", handled::add);

        assertThat(handled).isEmpty();
        assertThat(log).contains("is skipped");
    }

    @Test
    void aFailureOfTheListenerIsNotHidden() {
        ConsumerRecord<String, String> message = message(BOOKED);

        assertThatThrownBy(() -> reader.read(message, "appointment.booked", fact -> {
                    throw new IllegalStateException("the database is restarting");
                }))
                .hasMessage("the database is restarting");
    }

    private static ConsumerRecord<String, String> message(String text) {
        return new ConsumerRecord<>("healthpack.appointments", 2, 7L, "key", text);
    }
}
