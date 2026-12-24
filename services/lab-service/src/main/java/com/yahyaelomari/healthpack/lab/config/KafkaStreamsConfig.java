package com.yahyaelomari.healthpack.lab.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafkaStreams;
import org.springframework.kafka.config.StreamsBuilderFactoryBeanConfigurer;

/** Only prepares the stream. AlertStream starts it, once Kafka is there. */
@Configuration(proxyBeanMethods = false)
@EnableKafkaStreams
public class KafkaStreamsConfig {

    /**
     * Kafka Streams doesn't say goodbye when it stops, in case it comes back soon and still has its data. Ours is tiny,
     * and until Kafka gives up waiting, the alerts of this copy would wait too.
     */
    @Bean
    StreamsBuilderFactoryBeanConfigurer handOverAtOnce() {
        return stream -> stream.setLeaveGroupOnClose(true);
    }
}
