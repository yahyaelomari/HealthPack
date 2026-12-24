package com.yahyaelomari.healthpack.common.outbox;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Reports how long the oldest message of an outbox has been waiting. Normally that is a second. When it grows, the
 * broker is down or a message can't be sent, and nothing else would show it: the requests still succeed.
 */
@RequiredArgsConstructor
class OutboxAge implements MeterBinder {

    private static final String MESSAGES = """
            SELECT coalesce(extract(epoch FROM now() - min(created_at)), 0) FROM outbox_message""";
    private static final String EVENTS = """
            SELECT coalesce(extract(epoch FROM now() - min(created_at)), 0) FROM outbox_event""";

    private final JdbcClient jdbc;
    private final String outbox;
    private final String oldest;

    static OutboxAge ofMessages(JdbcClient jdbc) {
        return new OutboxAge(jdbc, "messages", MESSAGES);
    }

    static OutboxAge ofEvents(JdbcClient jdbc) {
        return new OutboxAge(jdbc, "events", EVENTS);
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("healthpack.outbox.age", this, OutboxAge::seconds)
                .description("How long the oldest message has been waiting to be sent")
                .baseUnit("seconds")
                .tag("outbox", outbox)
                .register(registry);
    }

    private double seconds() {
        return jdbc.sql(oldest).query(Double.class).single();
    }
}
