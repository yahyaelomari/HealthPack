package com.yahyaelomari.healthpack.clinical.event;

import static org.awaitility.Awaitility.await;

import com.redis.testcontainers.RedisContainer;
import com.yahyaelomari.healthpack.clinical.grpc.PatientState;
import com.yahyaelomari.healthpack.clinical.support.AbstractIntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.core.io.ClassPathResource;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.json.JsonMapper;

/** Facts from a real Kafka. The examples are the ones that patient-service, which publishes them, is tested with. */
@SpringBootTest(
        properties = {
            "spring.kafka.listener.auto-startup=true",
            "spring.kafka.consumer.properties.metadata.max.age.ms=500", // how often it looks for the topic
        })
@DirtiesContext // otherwise it goes on reading next to the tests that follow
class PatientListenerTest extends AbstractIntegrationTest {

    // Started once and never stopped here: Ryuk removes them when the test run ends.
    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0").withStartupAttempts(3);

    private static final RedisContainer REDIS = new RedisContainer("redis:8-alpine");

    static {
        KAFKA.start();
        REDIS.start();
    }

    private static final UUID EXAMPLE_PATIENT = UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001");

    private final DefaultKafkaProducerFactory<String, String> producers = new DefaultKafkaProducerFactory<>(
            Map.of("bootstrap.servers", KAFKA.getBootstrapServers()), new StringSerializer(), new StringSerializer());
    private final KafkaTemplate<String, String> kafka = new KafkaTemplate<>(producers);

    @Autowired
    private CacheManager caches;

    @DynamicPropertySource
    static void redis(DynamicPropertyRegistry properties) {
        properties.add("spring.data.redis.host", REDIS::getRedisHost);
        properties.add("spring.data.redis.port", REDIS::getRedisPort);
    }

    @AfterEach
    void nothingMoreIsSent() {
        producers.destroy();
    }

    /** Otherwise a visit could still be started with them for ten minutes. */
    @ParameterizedTest
    @ValueSource(strings = {"patient.deactivated", "patient.died"})
    void aPatientWhoLeftOrDiedNoLongerCountsAsActive(String type) throws IOException {
        Cache states = caches.getCache("patient-state");
        states.put(EXAMPLE_PATIENT, PatientState.ACTIVE);
        await().until(() -> states.get(EXAMPLE_PATIENT) != null); // it is written in the background

        JsonMapper.shared()
                .readTree(new ClassPathResource("events/patients.json").getContentAsString(StandardCharsets.UTF_8))
                .valueStream()
                .filter(fact -> fact.get("type").asString().equals(type))
                .forEach(fact -> kafka.send("healthpack.patients", EXAMPLE_PATIENT.toString(), fact.toString())
                        .join());

        await().atMost(Duration.ofSeconds(30)).until(() -> states.get(EXAMPLE_PATIENT) == null);
    }
}
