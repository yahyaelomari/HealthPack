package com.yahyaelomari.healthpack.common.kafka;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import java.util.Map;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;

/** What every Kafka listener does before its real work starts. */
@Slf4j
public class FactReader {

    /**
     * Hands a fact to {@code action}, under the correlation ID of the request that caused it. Facts of other types share
     * the topic and are passed over. So is a message that can't be read, or that lacks an ID which {@code action} asks
     * for: it would hold up everything behind it, and audit-service keeps it for whoever looks into it.
     *
     * <p>When {@code action} fails in any other way, Kafka brings the fact again, so it has to cope with one it has
     * already handled.
     */
    public void read(ConsumerRecord<String, String> message, String type, Consumer<Fact> action) {
        read(message, Map.of(type, action));
    }

    /** The same for a listener that several types of facts matter to: each has an action of its own. */
    public void read(ConsumerRecord<String, String> message, Map<String, Consumer<Fact>> actions) {
        try {
            Fact fact = Fact.read(message.value());
            Consumer<Fact> action = actions.get(fact.type());
            if (action == null) {
                return;
            }
            try (MDC.MDCCloseable _ = CorrelationId.open(CorrelationId.acceptOrCreate(fact.correlationId()))) {
                action.accept(fact);
            }
        } catch (UnreadableFactException e) {
            log.error(
                    "Message {} in partition {} of {} is skipped: {}",
                    message.offset(),
                    message.partition(),
                    message.topic(),
                    e.getMessage());
        }
    }
}
