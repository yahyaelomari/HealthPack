package com.yahyaelomari.healthpack.common.outbox;

import io.micrometer.observation.ObservationRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.MetadataRecoveryStrategy;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.ProducerListener;

/** Publishes facts to Kafka one after the other, so that a failure never lets a later fact overtake it. */
@Slf4j
class KafkaSender implements DisposableBean {

    /** Facts about one record share a partition. The number can't change later without mixing up their order. */
    private static final int PARTITIONS = 6;

    private static final int REQUEST_MILLIS = 5_000;
    private static final int DELIVERY_MILLIS = 10_000;
    private static final Duration PATIENCE = Duration.ofMillis(DELIVERY_MILLIS + 2_000L);

    private static final byte[] CONTENT_TYPE =
            "application/cloudevents+json; charset=utf-8".getBytes(StandardCharsets.UTF_8);

    private final DefaultKafkaProducerFactory<String, String> producers;
    private final KafkaTemplate<String, String> kafka;
    private final KafkaAdmin admin;
    private final NewTopic[] topics;
    private boolean topicsExist;

    /**
     * @param producerSettings how the service reaches Kafka, from its own configuration
     * @param adminSettings the same, for creating topics
     */
    KafkaSender(
            Map<String, Object> producerSettings,
            Map<String, Object> adminSettings,
            Set<String> topics,
            ObservationRegistry traces) {
        Map<String, Object> settings = new HashMap<>(producerSettings);
        settings.put(ProducerConfig.ACKS_CONFIG, "all");
        settings.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        // Every fact is waited for, so holding it back to fill a batch only costs time
        settings.put(ProducerConfig.LINGER_MS_CONFIG, 0);
        settings.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, REQUEST_MILLIS);
        settings.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, REQUEST_MILLIS);
        settings.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, DELIVERY_MILLIS);
        producers = new DefaultKafkaProducerFactory<>(settings, new StringSerializer(), new StringSerializer());
        kafka = new KafkaTemplate<>(producers);
        kafka.setObservationEnabled(true);
        kafka.setObservationRegistry(traces);
        // Our own log line says it with the fact's position, and without the fact itself
        kafka.setProducerListener(new ProducerListener<>() {});
        admin = topicCreator(adminSettings);
        this.topics = topics.stream().map(KafkaSender::keptForever).toArray(NewTopic[]::new);
    }

    /** @return how many Kafka has confirmed, counted from the first. It stops at the first failure */
    int send(List<OutboxEvent> events) {
        if (events.isEmpty() || !createTopics()) {
            return 0;
        }
        int confirmed = 0;
        for (OutboxEvent event : events) {
            if (!isConfirmed(event)) {
                break;
            }
            confirmed++;
        }
        return confirmed;
    }

    /**
     * Before the first fact and not at startup, so a service starts without Kafka. Left to Kafka itself, a topic
     * would get one partition and lose its facts after a week.
     */
    private boolean createTopics() {
        if (!topicsExist) {
            try {
                admin.createOrModifyTopics(topics);
                topicsExist = true;
            } catch (KafkaException e) {
                log.warn("Kafka is not answering, facts stay in the outbox: {}", e.getMessage());
            }
        }
        return topicsExist;
    }

    private boolean isConfirmed(OutboxEvent event) {
        ProducerRecord<String, String> message = new ProducerRecord<>(event.topic(), event.subject(), event.event());
        message.headers().add("content-type", CONTENT_TYPE);
        try {
            kafka.send(message).get(PATIENCE.toMillis(), TimeUnit.MILLISECONDS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | KafkaException e) {
            log.warn(
                    "Fact {} for {} stays in the outbox: {}",
                    event.position(),
                    event.topic(),
                    e.getClass().getSimpleName());
        }
        return false;
    }

    /** Left alone, this client waits a minute for a Kafka that is down, and logs thousands of lines a second. */
    private static KafkaAdmin topicCreator(Map<String, Object> adminSettings) {
        Map<String, Object> settings = new HashMap<>(adminSettings);
        settings.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, REQUEST_MILLIS);
        settings.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, REQUEST_MILLIS);
        settings.put(AdminClientConfig.METADATA_RECOVERY_STRATEGY_CONFIG, MetadataRecoveryStrategy.NONE.name);
        KafkaAdmin admin = new KafkaAdmin(settings);
        admin.setOperationTimeout((int) PATIENCE.toSeconds());
        return admin;
    }

    private static NewTopic keptForever(String topic) {
        return TopicBuilder.name(topic)
                .partitions(PARTITIONS)
                .config(TopicConfig.RETENTION_MS_CONFIG, "-1")
                .build();
    }

    @Override
    public void destroy() {
        producers.destroy();
    }
}
