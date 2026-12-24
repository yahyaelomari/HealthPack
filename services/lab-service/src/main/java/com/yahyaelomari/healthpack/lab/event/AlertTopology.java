package com.yahyaelomari.healthpack.lab.event;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.apache.kafka.common.serialization.Serdes;
import org.apache.kafka.streams.StreamsBuilder;
import org.apache.kafka.streams.kstream.Consumed;
import org.apache.kafka.streams.kstream.Produced;
import org.apache.kafka.streams.processor.api.Processor;
import org.apache.kafka.streams.processor.api.ProcessorContext;
import org.apache.kafka.streams.processor.api.Record;
import org.apache.kafka.streams.state.Stores;
import org.apache.kafka.streams.state.WindowStore;
import org.apache.kafka.streams.state.WindowStoreIterator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Turns critical values into alerts, with Kafka Streams. A laboratory often measures a dangerous value again at once, to
 * be sure. The practitioner must hear about it, but not five times, or the next alert gets ignored.
 *
 * <p>An alert can go out twice, after a crash, with the same ID. It never goes missing. docs/adr/0014 has the reasons.
 */
@Component
class AlertTopology {

    static final String ALERTS = "healthpack.lab-alerts";

    /** For each series, when an alert went out and for which value. */
    private static final String ALERTED = "alerted";

    private final Duration window;
    private final JsonMapper json;

    /** @param window how long the same value of the same patient stays quiet after an alert */
    AlertTopology(@Value("${healthpack.lab.critical-value.dedupe-window}") Duration window, JsonMapper json) {
        this.window = window;
        this.json = json;
    }

    @Autowired
    void describe(StreamsBuilder builder) {
        // In memory, because it is small. Kafka has a copy, from which the next owner of a partition fills its own
        builder.addStateStore(Stores.windowStoreBuilder(
                Stores.inMemoryWindowStore(ALERTED, window.multipliedBy(2), window, false),
                Serdes.String(),
                Serdes.String()));
        builder.stream(CriticalValues.TOPIC, Consumed.with(Serdes.String(), Serdes.String()))
                .process(() -> new RepeatFilter(window.toMillis(), json), ALERTED)
                .to(ALERTS, Produced.with(Serdes.String(), Serdes.String()));
    }

    private static final class RepeatFilter implements Processor<String, String, String, String> {

        private final long window;
        private final JsonMapper json;
        private ProcessorContext<String, String> context;
        private WindowStore<String, String> alerted;

        RepeatFilter(long window, JsonMapper json) {
            this.window = window;
            this.json = json;
        }

        @Override
        public void init(ProcessorContext<String, String> context) {
            this.context = context;
            this.alerted = context.getStateStore(ALERTED);
        }

        @Override
        public void process(Record<String, String> message) {
            JsonNode value = json.readTree(message.value());
            String id = value.get("id").asString();
            // When it was saved, not when it got here: after an outage, hours of values arrive in one second
            long savedAt = Instant.parse(value.get("time").asString()).toEpochMilli();
            if (isRepeat(message.key(), id, savedAt)) {
                return;
            }
            alerted.put(message.key(), id, savedAt);
            ObjectNode alert = alertFor(value);
            context.forward(message.withKey(alert.get("subject").asString()).withValue(alert.toString()));
        }

        /**
         * After a crash a value is read again, and its own alert may be in the store without ever having reached Kafka.
         * So it is only a repeat if the alert was for another value.
         */
        private boolean isRepeat(String series, String id, long savedAt) {
            try (WindowStoreIterator<String> nearby =
                    alerted.fetch(series, savedAt - window + 1, savedAt + window - 1)) {
                while (nearby.hasNext()) {
                    if (!nearby.next().value.equals(id)) {
                        return true;
                    }
                }
                return false;
            }
        }

        /** The same envelope with a new meaning. The ID follows from the value's, so readers recognise a second copy. */
        private static ObjectNode alertFor(JsonNode value) {
            ObjectNode alert = (ObjectNode) value.deepCopy();
            ObjectNode data = (ObjectNode) alert.get("data");
            String source = "alert for " + value.get("id").asString();
            alert.put(
                    "id",
                    UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8))
                            .toString());
            alert.put("type", "lab-result.critical");
            alert.set("subject", data.remove("labOrderId"));
            return alert;
        }
    }
}
