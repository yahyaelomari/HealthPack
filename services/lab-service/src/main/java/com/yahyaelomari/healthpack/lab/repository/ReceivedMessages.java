package com.yahyaelomari.healthpack.lab.repository;

import com.yahyaelomari.healthpack.lab.hl7.LabReport;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The numbers of the messages that are in the record. */
@Repository
@RequiredArgsConstructor
public class ReceivedMessages {

    private final JdbcClient jdbc;

    /**
     * Call it in the transaction that saves what is in the message. When the same message arrives twice at once, the
     * second one waits here until the first is saved.
     *
     * @param sender the login of the laboratory
     * @return false when the number was used before, by this message or by another one
     */
    public boolean add(String sender, LabReport message) {
        return jdbc.sql("""
                        INSERT INTO received_message (sender, application, facility, control_id)
                        VALUES (:sender, :application, :facility, :controlId)
                        ON CONFLICT DO NOTHING""")
                        .param("sender", sender)
                        .param("application", message.application())
                        .param("facility", message.facility())
                        .param("controlId", message.controlId())
                        .update()
                == 1;
    }
}
