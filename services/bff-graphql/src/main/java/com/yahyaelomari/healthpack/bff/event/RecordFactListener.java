package com.yahyaelomari.healthpack.bff.event;

import com.yahyaelomari.healthpack.bff.live.LiveProperties;
import com.yahyaelomari.healthpack.bff.live.RecordChanges;
import com.yahyaelomari.healthpack.bff.live.RecordPart;
import com.yahyaelomari.healthpack.common.kafka.Fact;
import com.yahyaelomari.healthpack.common.kafka.FactReader;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.WakeupException;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Hears what happens to patients, for the pages that are open right now.
 *
 * <p>This is no {@code @KafkaListener}, because those share the facts: each one is read by one copy of the service only.
 * A page is connected to one copy and nobody knows to which, so here every copy reads all partitions by itself. It
 * starts at the end and Kafka never learns how far it got, because what happened before a page was opened is on the
 * page already.
 */
@Slf4j
@Component
public class RecordFactListener implements SmartLifecycle {

    private static final Duration A_MOMENT = Duration.ofSeconds(1);
    private static final Duration LONGEST_STOP = Duration.ofSeconds(5);

    private final ConsumerFactory<String, String> kafka;
    private final KafkaProperties kafkaSettings;
    private final LiveProperties settings;
    private final FactReader facts;
    private final RecordChanges changes;

    private final AtomicReference<Consumer<String, String>> current = new AtomicReference<>();
    private Thread thread;
    private volatile boolean stopping;
    /** How many partitions, for the gauge. */
    private volatile int reading;

    public RecordFactListener(
            ConsumerFactory<String, String> kafka,
            KafkaProperties kafkaSettings,
            LiveProperties settings,
            FactReader facts,
            RecordChanges changes,
            MeterRegistry meters) {
        this.kafka = kafka;
        this.kafkaSettings = kafkaSettings;
        this.settings = settings;
        this.facts = facts;
        this.changes = changes;
        Gauge.builder("healthpack.live.partitions", this, listener -> listener.reading)
                .description("Kafka partitions that are read for open pages. 0 means that they hear nothing")
                .register(meters);
    }

    @Override
    public boolean isAutoStartup() {
        return kafkaSettings.getListener().isAutoStartup();
    }

    @Override
    public synchronized void start() {
        stopping = false;
        thread = Thread.ofPlatform().name("record-facts").daemon().start(this::listen);
    }

    @Override
    public synchronized boolean isRunning() {
        return thread != null && thread.isAlive();
    }

    @Override
    public synchronized void stop() {
        stopping = true;
        LockSupport.unpark(thread);
        Consumer<String, String> consumer = current.get();
        if (consumer != null) {
            consumer.wakeup();
        }
        try {
            thread.join(LONGEST_STOP);
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    /** Until the service stops. Without Kafka, pages simply hear nothing for a while. */
    private void listen() {
        while (!stopping) {
            try (Consumer<String, String> consumer = kafka.createConsumer()) {
                current.set(consumer);
                if (!stopping) { // stop() may have come before it could see this consumer
                    readWith(consumer);
                }
            } catch (WakeupException _) {
                log.debug("Woken up, because the service stops");
            } catch (RuntimeException e) {
                reading = 0;
                log.warn("Open pages hear of no changes until Kafka answers: {}", e.toString());
                LockSupport.parkNanos(settings.lookEvery().toNanos());
            }
        }
    }

    private void readWith(Consumer<String, String> consumer) {
        Set<TopicPartition> known = partitions(consumer);
        consumer.assign(known);
        consumer.seekToEnd(known);
        known.forEach(consumer::position); // seekToEnd alone waits for the first poll, and "from now on" means now
        reading = known.size();
        log.info("Open pages hear of changes from {} partitions", reading);
        changes.letAllConnectAgain();
        long looked = System.nanoTime();
        while (!stopping) {
            if (System.nanoTime() - looked > settings.lookEvery().toNanos()) {
                known = withNewPartitions(consumer, known);
                looked = System.nanoTime();
            }
            if (known.isEmpty()) {
                LockSupport.parkNanos(A_MOMENT.toNanos()); // Kafka refuses to read from nowhere
            } else {
                consumer.poll(A_MOMENT).forEach(this::read);
            }
        }
    }

    private Set<TopicPartition> partitions(Consumer<String, String> consumer) {
        Map<String, List<PartitionInfo>> topics = consumer.listTopics();
        return settings.topics().stream()
                .flatMap(topic -> topics.getOrDefault(topic, List.of()).stream())
                .map(partition -> new TopicPartition(partition.topic(), partition.partition()))
                .collect(Collectors.toSet());
    }

    /** What is in a new partition came after the last look, so it is read from its beginning. */
    private Set<TopicPartition> withNewPartitions(Consumer<String, String> consumer, Set<TopicPartition> known) {
        Set<TopicPartition> all = new HashSet<>(known);
        try {
            all.addAll(partitions(consumer));
        } catch (TimeoutException _) {
            reading = 0; // Kafka is away. This consumer finds it again, and goes on where it was
            return known;
        }
        reading = all.size();
        if (all.size() > known.size()) {
            Set<TopicPartition> added = new HashSet<>(all);
            added.removeAll(known);
            consumer.assign(all);
            consumer.seekToBeginning(added);
            log.info("Open pages hear of changes from {} partitions, {} of them new", reading, added.size());
        }
        return all;
    }

    private void read(ConsumerRecord<String, String> message) {
        String type = typeOf(message.value());
        Set<RecordPart> changed = RecordPart.changedBy(type);
        if (!changed.isEmpty()) {
            facts.read(message, type, fact -> tell(fact, changed));
        }
    }

    /** @return nothing when it can't be read. audit-service reads the same topics, and keeps such a message */
    private static String typeOf(String message) {
        try {
            return JsonMapper.shared().readTree(message).path("type").asString("");
        } catch (JacksonException | IllegalArgumentException _) {
            return "";
        }
    }

    private void tell(Fact fact, Set<RecordPart> changed) {
        UUID patientId = fact.idOf("patientId");
        for (RecordPart part : changed) {
            if (part == RecordPart.TIMELINE && fact.type().equals(RecordPart.LAB_RESULT)) {
                // clinical-service hears of the report at this very moment, and only then writes it into the timeline
                changes.changedAfter(settings.timelineDelay(), patientId, part);
            } else {
                changes.changed(patientId, part);
            }
        }
    }
}
