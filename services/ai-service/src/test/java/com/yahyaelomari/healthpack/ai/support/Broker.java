package com.yahyaelomari.healthpack.ai.support;

import org.testcontainers.kafka.KafkaContainer;

/** One real Kafka for all tests that need it. */
public final class Broker {

    public static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.0").withStartupAttempts(3);

    static {
        KAFKA.start();
    }

    private Broker() {}
}
