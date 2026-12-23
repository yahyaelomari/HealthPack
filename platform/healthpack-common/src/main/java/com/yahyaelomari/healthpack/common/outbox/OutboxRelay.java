package com.yahyaelomari.healthpack.common.outbox;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Sends the waiting messages and deletes each one once the broker has confirmed it. When the broker is
 * down they simply wait. A crash between the confirmation and the delete sends a message twice, so
 * receivers must recognise a message ID they have already handled.
 */
@RequiredArgsConstructor
public class OutboxRelay {

    /** How many messages of each queue to send at once. */
    private static final int BATCH = 100;

    /** Well under the lock's two minutes. What is left is for the next run, a second later. */
    private static final Duration LONGEST_RUN = Duration.ofMinutes(1);

    private final JdbcClient jdbc;
    private final RabbitSender sender;

    /** Only one copy of the service at a time, otherwise two could send the same messages out of order. */
    @Scheduled(
            initialDelayString = "${healthpack.outbox.interval:1s}",
            fixedDelayString = "${healthpack.outbox.interval:1s}")
    @SchedulerLock(name = "outbox-relay", lockAtMostFor = "2m")
    public void sendWaiting() {
        long end = System.nanoTime() + LONGEST_RUN.toNanos();
        List<OutboxMessage> batch;
        List<Long> sent;
        do {
            batch = oldest();
            sent = sender.send(batch);
            delete(sent);
        } while (batch.size() >= BATCH && !sent.isEmpty() && System.nanoTime() < end);
    }

    /** The oldest of each queue: messages for a queue that doesn't exist must not hold up the other queues. */
    private List<OutboxMessage> oldest() {
        return jdbc.sql("""
                        SELECT position, id, queue, type, data, correlation_id, created_at
                        FROM (SELECT *, row_number() OVER (PARTITION BY queue ORDER BY position) AS place
                              FROM outbox_message) AS waiting
                        WHERE place <= :batch ORDER BY position""").param("batch", BATCH).query(OutboxRelay::toMessage).list();
    }

    private void delete(List<Long> positions) {
        if (!positions.isEmpty()) {
            jdbc.sql("DELETE FROM outbox_message WHERE position IN (:positions)")
                    .param("positions", positions)
                    .update();
        }
    }

    private static OutboxMessage toMessage(ResultSet row, int number) throws SQLException {
        return new OutboxMessage(
                row.getLong("position"),
                row.getObject("id", UUID.class),
                row.getString("queue"),
                row.getString("type"),
                row.getString("data"),
                row.getString("correlation_id"),
                row.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
