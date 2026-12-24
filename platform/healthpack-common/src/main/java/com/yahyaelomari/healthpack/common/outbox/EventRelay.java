package com.yahyaelomari.healthpack.common.outbox;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Publishes the waiting facts and deletes each one once Kafka has confirmed it. When Kafka is down they simply
 * wait. A crash between the confirmation and the delete publishes a fact twice, so readers must recognise an ID
 * they have already handled.
 */
@RequiredArgsConstructor
public class EventRelay {

    private static final int BATCH = 100;

    /** Well under the lock's two minutes. What is left is for the next run, a second later. */
    private static final Duration LONGEST_RUN = Duration.ofMinutes(1);

    private final JdbcClient jdbc;
    private final KafkaSender sender;
    private final Set<String> topics;

    /**
     * Only one copy of the service at a time, otherwise two could publish the same facts out of order.
     *
     * <p>At a fixed rate, because such a job gets a thread of its own. Jobs with a fixed delay share one, and
     * there a Kafka that doesn't answer would hold up the messages for RabbitMQ too.
     */
    @Scheduled(
            initialDelayString = "${healthpack.outbox.interval:1s}",
            fixedRateString = "${healthpack.outbox.interval:1s}")
    @SchedulerLock(name = "event-relay", lockAtMostFor = "2m")
    public void publishWaiting() {
        long end = System.nanoTime() + LONGEST_RUN.toNanos();
        for (String topic : topics) {
            int confirmed;
            do {
                List<OutboxEvent> batch = oldest(topic);
                confirmed = sender.send(batch);
                delete(batch.subList(0, confirmed));
            } while (confirmed == BATCH && System.nanoTime() < end);
        }
    }

    private List<OutboxEvent> oldest(String topic) {
        return jdbc.sql("""
                        SELECT position, topic, subject, event FROM outbox_event
                        WHERE topic = :topic ORDER BY position LIMIT :batch""")
                .param("topic", topic)
                .param("batch", BATCH)
                .query(OutboxEvent.class)
                .list();
    }

    private void delete(List<OutboxEvent> events) {
        if (!events.isEmpty()) {
            jdbc.sql("DELETE FROM outbox_event WHERE position IN (:positions)")
                    .param(
                            "positions",
                            events.stream().map(OutboxEvent::position).toList())
                    .update();
        }
    }
}
