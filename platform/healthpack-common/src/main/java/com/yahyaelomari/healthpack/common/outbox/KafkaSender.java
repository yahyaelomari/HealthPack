package com.yahyaelomari.healthpack.common.outbox;

import io.micrometer.observation.ObservationRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.ProducerListener;

/** Publishes facts to Kafka one after the other, so that a failure never lets a later fact overtake it. */
@Slf4j
class KafkaSender implements DisposableBean {

    private static final int REQUEST_MILLIS = 5_000;
    private static final int DELIVERY_MILLIS = 10_000;
    private static final Duration PATIENCE = Duration.ofMillis(DELIVERY_MILLIS + 2_000L);

    private static final byte[] CONTENT_TYPE =
            "application/cloudevents+json; charset=utf-8".getBytes(StandardCharsets.UTF_8);

    private final DefaultKafkaProducerFactory<String, String> producers;
    private final KafkaTemplate<String, String> kafka;
    private final EventTopics topics;

    /** @param producerSettings how the service reaches Kafka, from its own configuration */
    KafkaSender(Map<String, Object> producerSettings, EventTopics topics, ObservationRegistry traces) {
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
        this.topics = topics;
    }

    /** @return how many Kafka has confirmed, counted from the first. It stops at the first failure */
    int send(List<OutboxEvent> events) {
        if (events.isEmpty() || !topics.create()) {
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

    @Override
    public void destroy() {
        producers.destroy();
    }
}
