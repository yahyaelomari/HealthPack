package com.yahyaelomari.healthpack.bff.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.yahyaelomari.healthpack.bff.access.Login;
import com.yahyaelomari.healthpack.bff.live.LiveProperties;
import com.yahyaelomari.healthpack.bff.live.RecordChanges;
import com.yahyaelomari.healthpack.bff.live.RecordPart;
import com.yahyaelomari.healthpack.bff.support.Broker;
import com.yahyaelomari.healthpack.common.kafka.FactReader;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.testcontainers.DockerClientFactory;
import reactor.core.scheduler.Schedulers;

/** How the facts are heard, with a real Kafka: when it isn't there yet, when it goes away, and when it grows. */
class RecordFactListenerTest {

    private static final Set<RecordPart> ALL = EnumSet.allOf(RecordPart.class);

    /** Nothing listens on this port. */
    private static final String NOBODY_THERE = "localhost:1";

    /** Asked again for each new connection. */
    private volatile String kafka = Broker.KAFKA.getBootstrapServers();

    private final UUID patient = UUID.randomUUID();
    private final String topic = "live-" + UUID.randomUUID();
    private final List<Copy> copies = new ArrayList<>();

    @AfterEach
    void stop() {
        copies.forEach(copy -> copy.listener.stop());
    }

    @Test
    void everyCopyHearsEveryFactAndNothingFromBefore() {
        Broker.create(topic);
        Broker.send(topic, Broker.example("prescription.issued", patient));
        Copy one = started(topic);
        Copy two = started(topic);
        one.awaitReady();
        two.awaitReady();
        List<RecordPart> heardByOne = one.listen();
        List<RecordPart> heardByTwo = two.listen();

        Broker.send(topic, Broker.example("encounter.started", patient));
        Broker.send(topic, Broker.example("appointment.moved", patient));

        assertHeard(heardByOne, RecordPart.TIMELINE, RecordPart.APPOINTMENTS);
        assertHeard(heardByTwo, RecordPart.TIMELINE, RecordPart.APPOINTMENTS);
    }

    /** The service that publishes to a topic also creates it, so it can be missing when this one starts. */
    @Test
    void topicsAndPartitionsThatComeLaterAreHeardFromTheirBeginning() {
        String later = "live-" + UUID.randomUUID();
        Copy copy = started(topic, later);
        copy.awaitReady();
        List<RecordPart> heard = copy.listen();

        Broker.create(later);
        Broker.send(later, Broker.example("prescription.issued", patient));
        copy.awaitPartitions(6);
        assertHeard(heard, RecordPart.PRESCRIPTIONS);

        Broker.create(topic);
        Broker.grow(later, 7);
        Broker.sendTo(later, 6, Broker.example("encounter.finished", patient));
        copy.awaitPartitions(13);
        assertHeard(heard, RecordPart.PRESCRIPTIONS, RecordPart.TIMELINE);
    }

    @Test
    void withoutKafkaItWaitsUntilThereIsOne() {
        Broker.create(topic);
        kafka = NOBODY_THERE;
        Copy copy = started(topic);
        await().during(Duration.ofSeconds(3)).until(copy.listener::isRunning);
        assertThat(copy.partitions()).isZero();
        assertThat(copy.firstPageEnded).isFalse();

        kafka = Broker.KAFKA.getBootstrapServers();

        copy.awaitReady();
        assertThat(copy.partitions()).isEqualTo(6);
        List<RecordPart> heard = copy.listen();
        Broker.send(topic, Broker.example("prescription.issued", patient));
        assertHeard(heard, RecordPart.PRESCRIPTIONS);
    }

    @Test
    void itStopsAtOnceWhileKafkaIsAway() {
        kafka = NOBODY_THERE;
        Copy copy = started(topic);
        await().during(Duration.ofMillis(500)).until(copy.listener::isRunning);
        long start = System.nanoTime();

        copy.listener.stop();

        assertThat(copy.listener.isRunning()).isFalse();
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void itCanStartAgainAfterAStop() {
        Broker.create(topic);
        Copy copy = started(topic);
        copy.awaitReady();
        copy.listener.stop();
        assertThat(copy.listener.isRunning()).isFalse();
        AtomicBoolean connectsAgain = new AtomicBoolean();
        copy.changes
                .of(patient, ALL, login())
                .doOnComplete(() -> connectsAgain.set(true))
                .subscribe();

        copy.listener.start();

        await().atMost(Duration.ofSeconds(30)).untilTrue(connectsAgain);
        List<RecordPart> heard = copy.listen();
        Broker.send(topic, Broker.example("prescription.issued", patient));
        assertHeard(heard, RecordPart.PRESCRIPTIONS);
    }

    /** Whoever was connected stays connected and misses nothing. */
    @Test
    void whenKafkaIsBackItGoesOnWhereItWas() {
        Broker.create(topic);
        Copy copy = started(topic);
        copy.awaitReady();
        List<RecordPart> heard = copy.listen();
        var docker = DockerClientFactory.instance().client();
        String container = Broker.KAFKA.getContainerId();

        docker.pauseContainerCmd(container).exec();
        try {
            copy.awaitPartitions(0);
        } finally {
            docker.unpauseContainerCmd(container).exec();
        }
        Broker.send(topic, Broker.example("encounter.started", patient));

        assertHeard(heard, RecordPart.TIMELINE);
        copy.awaitPartitions(6);
    }

    private Copy started(String... topics) {
        Copy copy = new Copy(List.of(topics));
        copies.add(copy);
        copy.listener.start();
        return copy;
    }

    private static void assertHeard(List<RecordPart> heard, RecordPart... parts) {
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(() -> assertThat(heard).containsExactlyInAnyOrder(parts));
    }

    private static Login login() {
        return new Login("somebody", Set.of(), null);
    }

    /** One copy of the service, as far as this is concerned. */
    private final class Copy {

        private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
        private final RecordChanges changes;
        private final RecordFactListener listener;
        /** Whoever connected before the listener could hear anything has to connect again. */
        private final AtomicBoolean firstPageEnded = new AtomicBoolean();

        private Copy(List<String> topics) {
            LiveProperties settings = new LiveProperties(
                    topics,
                    Duration.ofMillis(300),
                    Duration.ofMillis(100),
                    Duration.ofMinutes(5),
                    5,
                    Duration.ofSeconds(15));
            changes = new RecordChanges(settings, Schedulers.parallel(), meters);
            DefaultKafkaConsumerFactory<String, String> consumers = new DefaultKafkaConsumerFactory<>(
                    Map.of(
                            "enable.auto.commit",
                            false,
                            "allow.auto.create.topics",
                            false,
                            "request.timeout.ms",
                            1000,
                            "default.api.timeout.ms",
                            1000),
                    new StringDeserializer(),
                    new StringDeserializer());
            consumers.setBootstrapServersSupplier(() -> kafka);
            listener = new RecordFactListener(
                    consumers, new KafkaProperties(), settings, new FactReader(), changes, meters);
            changes.of(patient, ALL, login())
                    .doOnComplete(() -> firstPageEnded.set(true))
                    .subscribe();
        }

        private void awaitReady() {
            await().atMost(Duration.ofSeconds(30)).untilTrue(firstPageEnded);
        }

        private List<RecordPart> listen() {
            List<RecordPart> heard = new CopyOnWriteArrayList<>();
            changes.of(patient, ALL, login()).subscribe(heard::add);
            return heard;
        }

        private double partitions() {
            return meters.get("healthpack.live.partitions").gauge().value();
        }

        private void awaitPartitions(int count) {
            await().atMost(Duration.ofSeconds(30)).until(() -> partitions() == count);
        }
    }
}
