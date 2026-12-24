package com.yahyaelomari.healthpack.common.outbox;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Messages that must be sent if, and only if, a change is saved. A message is stored as a row in the same
 * transaction as the change, so both are kept or neither is. {@link OutboxRelay} sends it afterwards.
 *
 * <p>A service that uses it sets {@code healthpack.outbox.enabled=true} and creates the table
 * {@code outbox_message} in its own migration.
 */
@RequiredArgsConstructor
public class Outbox {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    /**
     * Outside a transaction this fails, because the message would no longer be tied to any change.
     *
     * @param queue where it goes
     * @param type what it is, such as {@code appointment-booked}
     * @param data sent as JSON. The patient's ID, and only what the receiver can't do its work without. Never a name or
     *     an address: messages are stored in more places than one
     * @return the message's ID, by which a receiver recognises one it already handled
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID add(String queue, String type, Object data) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                        INSERT INTO outbox_message (id, queue, type, data, correlation_id)
                        VALUES (:id, :queue, :type, CAST(:data AS jsonb), :correlationId)""")
                .param("id", id)
                .param("queue", queue)
                .param("type", type)
                .param("data", json.writeValueAsString(data))
                .param("correlationId", CorrelationId.current())
                .update();
        return id;
    }
}
