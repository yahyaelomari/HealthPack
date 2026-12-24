package com.yahyaelomari.healthpack.common.outbox;

import io.micrometer.observation.ObservationRegistry;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.ProducerFactory;
import tools.jackson.databind.json.JsonMapper;

/** Gives a service an {@link EventOutbox}, if it names the topics it publishes to. It needs the table for it. */
@AutoConfiguration(after = {JdbcClientAutoConfiguration.class, KafkaAutoConfiguration.class})
@ConditionalOnProperty("healthpack.events.topics")
public class EventOutboxAutoConfiguration {

    @Bean
    EventOutbox eventOutbox(
            JdbcClient jdbc,
            JsonMapper json,
            @Value("${spring.application.name}") String source,
            @Value("${healthpack.events.topics}") Set<String> topics) {
        return new EventOutbox(jdbc, json, source, topics);
    }

    @Bean
    EventTopics eventTopics(
            KafkaAdmin admin,
            @Value("${healthpack.events.topics}") Set<String> topics,
            @Value("${spring.application.name}") String service) {
        return new EventTopics(admin.getConfigurationProperties(), topics, service);
    }

    @Bean
    KafkaSender kafkaSender(
            ProducerFactory<?, ?> producers, EventTopics topics, ObjectProvider<ObservationRegistry> traces) {
        return new KafkaSender(
                producers.getConfigurationProperties(), topics, traces.getIfAvailable(() -> ObservationRegistry.NOOP));
    }

    @Bean
    EventRelay eventRelay(
            JdbcClient jdbc, KafkaSender sender, @Value("${healthpack.events.topics}") Set<String> topics) {
        return new EventRelay(jdbc, sender, topics);
    }

    @Bean
    OutboxAge eventOutboxAge(JdbcClient jdbc) {
        return OutboxAge.ofEvents(jdbc);
    }
}
