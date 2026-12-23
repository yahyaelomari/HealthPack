package com.yahyaelomari.healthpack.lab.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.apache.kafka.streams.KeyValue;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.StreamsConfig;
import org.apache.kafka.streams.TestInputTopic;
import org.apache.kafka.streams.TestOutputTopic;
import org.apache.kafka.streams.TopologyTestDriver;
import org.apache.kafka.streams.errors.LogAndContinueProcessingExceptionHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Which critical values become an alert. No Kafka here: CriticalAlertTest has a real one. */
class AlertTopologyTest {

    private static final Instant START = Instant.parse("2099-01-11T15:30:00Z");
    private static final String POTASSIUM = "potassium of one patient";

    private final JsonMapper json = JsonMapper.shared();
    private final UUID order = UUID.randomUUID();

    private TopologyTestDriver driver;
    private TestInputTopic<String, String> values;
    private TestOutputTopic<String, String> alerts;

    @BeforeEach
    void start() {
        StreamsBuilder builder = new StreamsBuilder();
        new AlertTopology(Duration.ofMinutes(15), json).describe(builder);
        Properties settings = new Properties();
        // The one in application.properties
        settings.put(
                StreamsConfig.PROCESSING_EXCEPTION_HANDLER_CLASS_CONFIG,
                LogAndContinueProcessingExceptionHandler.class);
        driver = new TopologyTestDriver(builder.build(), settings);
        values = driver.createInputTopic(CriticalValues.TOPIC, new StringSerializer(), new StringSerializer());
        alerts = driver.createOutputTopic(AlertTopology.ALERTS, new StringDeserializer(), new StringDeserializer());
    }

    @AfterEach
    void stop() {
        driver.close();
    }

    @Test
    void anAlertIsAboutTheOrderAndDoesNotSayWhatWasMeasured() throws IOException {
        JsonNode example = json.readTree(
                        new ClassPathResource("events/lab-alerts.json").getContentAsString(StandardCharsets.UTF_8))
                .get(0);
        ObjectNode value = (ObjectNode) example.deepCopy();
        value.put("type", "lab-value.critical").put("subject", POTASSIUM);
        ((ObjectNode) value.get("data")).set("labOrderId", example.get("subject"));

        values.pipeInput(POTASSIUM, value.toString());

        KeyValue<String, String> alert = alerts.readKeyValue();
        assertThat(alert.key).isEqualTo(example.get("subject").asString());
        assertThat(((ObjectNode) json.readTree(alert.value)).without("id"))
                .isEqualTo(((ObjectNode) example.deepCopy()).without("id"));
    }

    @ParameterizedTest
    @CsvSource({
        "PT0S,      1",
        "PT14M59S,  1",
        "PT15M,     2",
        // Two copies of the service can save values in another order than their times
        "-PT14M59S, 1",
        "-PT15M,    2",
    })
    void aRepeatWithinFifteenMinutesIsQuiet(Duration later, int expected) {
        values.pipeInput(POTASSIUM, value(UUID.randomUUID(), START));
        values.pipeInput(POTASSIUM, value(UUID.randomUUID(), START.plus(later)));

        assertThat(alerts.readValuesToList()).hasSize(expected);
    }

    @Test
    void aPatientWhoStaysInDangerIsReportedAgainAndAgain() {
        for (int minute = 0; minute <= 60; minute += 5) {
            values.pipeInput(POTASSIUM, value(UUID.randomUUID(), START.plus(Duration.ofMinutes(minute))));
        }

        // At 0, 15, 30, 45 and 60 minutes: the quiet ones in between don't make the silence longer
        assertThat(alerts.readValuesToList()).hasSize(5);
    }

    @Test
    void anotherSeriesHasAlertsOfItsOwn() {
        values.pipeInput(POTASSIUM, value(UUID.randomUUID(), START));
        values.pipeInput("glucose of the same patient", value(UUID.randomUUID(), START));

        assertThat(alerts.readValuesToList()).hasSize(2);
    }

    /** Kafka Streams reads again whatever it isn't sure about after a crash. */
    @Test
    void aValueThatIsReadTwiceGivesTheSameAlertAgainInsteadOfNone() {
        String value = value(UUID.randomUUID(), START);
        values.pipeInput(POTASSIUM, value);
        values.pipeInput(POTASSIUM, value(UUID.randomUUID(), START.plusSeconds(60)));
        values.pipeInput(POTASSIUM, value);

        List<String> sent = alerts.readValuesToList();
        assertThat(sent).hasSize(2);
        assertThat(sent.getFirst()).isEqualTo(sent.getLast());
    }

    @Test
    void aMessageThatCannotBeReadDoesNotSilenceTheNextOne() {
        values.pipeInput(POTASSIUM, "not a value");
        values.pipeInput(POTASSIUM, value(UUID.randomUUID(), START));

        assertThat(alerts.readValuesToList()).hasSize(1);
    }

    private String value(UUID id, Instant savedAt) {
        return """
                {"specversion": "1.0", "id": "%s", "source": "lab-service", "type": "lab-value.critical",
                 "subject": "%s", "time": "%s", "data": {"labOrderId": "%s"}}""".formatted(id, UUID.randomUUID(), savedAt, order);
    }
}
