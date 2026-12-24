package com.yahyaelomari.healthpack.bff.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewPartitions;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.core.io.ClassPathResource;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** One real Kafka for all tests that need it, with the topics that the other services make. */
public final class Broker {

    public static final int PARTITIONS = 6;
    public static final List<String> TOPICS = List.of("appointments", "encounters", "lab-orders", "prescriptions");
    public static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0").withStartupAttempts(3);

    /** The patient in all the examples. */
    private static final String PATIENT = "bbbbbbbb-0000-4000-8000-000000000001";

    private static final KafkaTemplate<String, String> SENDER;

    static {
        KAFKA.start();
        TOPICS.forEach(topic -> create("healthpack." + topic));
        SENDER = new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(
                Map.of("bootstrap.servers", KAFKA.getBootstrapServers()),
                new StringSerializer(),
                new StringSerializer()));
    }

    private Broker() {}

    public static void create(String topic) {
        try (Admin admin = admin()) {
            admin.createTopics(List.of(new NewTopic(topic, PARTITIONS, (short) 1)))
                    .all()
                    .toCompletionStage()
                    .toCompletableFuture()
                    .join();
        }
    }

    public static void grow(String topic, int partitions) {
        try (Admin admin = admin()) {
            admin.createPartitions(Map.of(topic, NewPartitions.increaseTo(partitions)))
                    .all()
                    .toCompletionStage()
                    .toCompletableFuture()
                    .join();
        }
    }

    /** The agreed examples of a topic. */
    public static List<JsonNode> examples(String topic) {
        try {
            JsonNode all = JsonMapper.shared()
                    .readTree(new ClassPathResource("events/" + topic + ".json")
                            .getContentAsString(StandardCharsets.UTF_8));
            return StreamSupport.stream(all.spliterator(), false).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The agreed example of a type, about this patient. */
    public static String example(String type, UUID patientId) {
        return TOPICS.stream()
                .flatMap(topic -> examples(topic).stream())
                .filter(fact -> fact.path("type").asString().equals(type))
                .findFirst()
                .orElseThrow()
                .toString()
                .replace(PATIENT, patientId.toString());
    }

    public static void publish(String topic, String type, UUID patientId) {
        send("healthpack." + topic, example(type, patientId));
    }

    /** With one key, so they are read in this order. */
    public static void send(String topic, String message) {
        SENDER.send(topic, "one-key", message).join();
    }

    public static void sendTo(String topic, int partition, String message) {
        SENDER.send(topic, partition, "one-key", message).join();
    }

    private static Admin admin() {
        return Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()));
    }
}
