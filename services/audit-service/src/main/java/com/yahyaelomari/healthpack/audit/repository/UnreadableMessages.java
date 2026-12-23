package com.yahyaelomari.healthpack.audit.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Messages that are no facts. Kept, so that nothing in a topic goes missing without a trace. */
@Repository
@RequiredArgsConstructor
public class UnreadableMessages {

    private final JdbcClient jdbc;

    /** The same message again changes nothing. */
    public void keep(String topic, int partition, long offset, String message, String problem) {
        jdbc.sql("""
                        INSERT INTO unreadable_message (topic, partition_number, offset_number, message, problem)
                        VALUES (:topic, :partition, :offset, :message, :problem)
                        ON CONFLICT DO NOTHING""")
                .param("topic", topic)
                .param("partition", partition)
                .param("offset", offset)
                // PostgreSQL can't store this one character in a text
                .param("message", message == null ? null : message.replace("\0", ""))
                .param("problem", problem)
                .update();
    }
}
