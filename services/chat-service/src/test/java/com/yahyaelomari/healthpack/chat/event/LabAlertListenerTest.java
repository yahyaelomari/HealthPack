package com.yahyaelomari.healthpack.chat.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.chat.support.Broker;
import com.yahyaelomari.healthpack.chat.support.ChatApi;
import com.yahyaelomari.healthpack.chat.support.LiveClient;
import com.yahyaelomari.healthpack.chat.support.LiveClient.Frames;
import com.yahyaelomari.healthpack.chat.support.OtherServices;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A dangerous lab value, from a real Kafka to the browser of the practitioner. */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.kafka.listener.auto-startup=true",
            "spring.kafka.consumer.auto-offset-reset=earliest", // the topic may be there before the listener is
            "spring.kafka.consumer.properties.metadata.max.age.ms=500", // how often it looks for the topic
        })
@AutoConfigureMockMvc
@DirtiesContext // otherwise it goes on reading next to the tests that follow
@ExtendWith(OutputCaptureExtension.class)
class LabAlertListenerTest extends AbstractIntegrationTest {

    @ServiceConnection
    static final KafkaContainer KAFKA = Broker.KAFKA;

    private static final String TOPIC = "healthpack.lab-alerts";
    private static final String ORDER = "12121212-0000-4000-8000-000000000002";
    private static final String PRACTITIONER = "cccccccc-0000-4000-8000-000000000001";

    private final DefaultKafkaProducerFactory<String, String> producers = new DefaultKafkaProducerFactory<>(
            Map.of("bootstrap.servers", KAFKA.getBootstrapServers()), new StringSerializer(), new StringSerializer());
    private final KafkaTemplate<String, String> kafka = new KafkaTemplate<>(producers);
    private final Caller practitioner = OtherServices.practitioner();

    @LocalServerPort
    private int port;

    @Autowired
    private MockMvc mockMvc;

    /** The agreed one, for the practitioner of this test. */
    private String alert;

    @BeforeEach
    void somethingIsDangerous() throws IOException {
        alert = JsonMapper.shared()
                .readTree(new ClassPathResource("events/lab-alerts.json").getContentAsString(StandardCharsets.UTF_8))
                .get(0)
                .toString()
                .replace(PRACTITIONER, practitioner.practitionerId().toString());
    }

    @AfterEach
    void nothingMoreIsSent() {
        producers.destroy();
    }

    @Test
    void onlyThePractitionerWhoOrderedTheTestSeesTheAlert() throws Exception {
        try (LiveClient theirs = connect(practitioner);
                LiveClient ofAnother = connect(OtherServices.practitioner())) {
            Frames alerts = theirs.subscribe("/user/queue/alerts");
            Frames otherAlerts = ofAnother.subscribe("/user/queue/alerts");

            send(alert);

            JsonNode frame = alerts.next();
            assertThat(frame.toString()).isEqualTo("""
                    {"id":"eeeeeeee-0000-4000-8000-000000000055","labOrderId":"12121212-0000-4000-8000-000000000002",\
                    "patientId":"bbbbbbbb-0000-4000-8000-000000000001","at":"2099-01-11T15:30:00Z"}""");
            assertThat(otherAlerts.isEmpty()).isTrue();
        }
    }

    @Test
    void whatIsNoAlertHoldsUpNothingAndIsNotLogged(CapturedOutput log) throws Exception {
        try (LiveClient theirs = connect(practitioner)) {
            Frames alerts = theirs.subscribe("/user/queue/alerts");

            send("this is not JSON");
            send(alert.replace("practitionerId", "somebodyElse"));
            send(alert.replace(ORDER, "potassium 6.9"));
            send(alert.replace("lab-result.critical", "lab-result.read"));
            send(alert);

            assertThat(alerts.next().path("labOrderId").asString()).isEqualTo(ORDER);
            assertThat(alerts.isEmpty()).isTrue();
            assertThat(log).doesNotContain("this is not JSON", "somebodyElse", "potassium 6.9");
        }
    }

    private LiveClient connect(Caller caller) throws Exception {
        return LiveClient.connect(port, new ChatApi(mockMvc).ticket(caller));
    }

    /** With one key, so they are read in this order. */
    private void send(String fact) {
        kafka.send(TOPIC, UUID.nameUUIDFromBytes(new byte[1]).toString(), fact).join();
    }
}
