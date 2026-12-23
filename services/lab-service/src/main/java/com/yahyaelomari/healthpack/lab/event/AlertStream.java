package com.yahyaelomari.healthpack.lab.event;

import com.yahyaelomari.healthpack.common.outbox.EventTopics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.streams.KafkaStreams;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Keeps {@link AlertTopology} running, in every copy of the service. Kafka Streams gives up for good when a topic is
 * missing or Kafka stays away too long, and then nobody would hear about a dangerous value any more.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class AlertStream {

    private final StreamsBuilderFactoryBean stream;
    private final EventTopics topics;

    /** At a fixed rate it has a thread of its own, so waiting for Kafka holds up no other job. */
    @Scheduled(fixedRateString = "${healthpack.lab.critical-value.check-interval}")
    synchronized void keepRunning() {
        KafkaStreams current = stream.getKafkaStreams();
        if (current != null && current.state().hasCompletedShutdown()) {
            log.error("The stream of critical lab values had stopped ({}). It is started again", current.state());
            stream.stop();
        }
        if (!stream.isRunning() && topics.create()) {
            stream.start();
        }
    }
}
