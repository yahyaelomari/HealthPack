package com.yahyaelomari.healthpack.lab.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Which messages are already in the record. */
@Repository
@RequiredArgsConstructor
public class ReceivedMessages {

    private final JdbcClient jdbc;

    /**
     * Call it in the transaction that saves what is in the message. When the same message arrives twice at once, the
     * second one waits here until the first is saved.
     *
     * @return false when it was received before
     */
    public boolean add(String sender, String controlId) {
        return jdbc.sql("""
                        INSERT INTO received_message (sender, control_id) VALUES (:sender, :controlId)
                        ON CONFLICT DO NOTHING""")
                        .param("sender", sender)
                        .param("controlId", controlId)
                        .update()
                == 1;
    }
}
