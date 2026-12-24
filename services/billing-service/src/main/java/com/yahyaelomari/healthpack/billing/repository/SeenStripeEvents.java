package com.yahyaelomari.healthpack.billing.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Remembers for ever which of Stripe's events have counted. */
@Repository
@RequiredArgsConstructor
public class SeenStripeEvents {

    private final JdbcClient jdbc;

    /**
     * Call it in the transaction that changes what the event is about. When the same event arrives twice at the same
     * moment, the second one waits here until the first one is saved.
     *
     * @return whether it is the first time
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean isFirst(String id, String type) {
        return jdbc.sql("INSERT INTO stripe_event (id, type) VALUES (:id, :type) ON CONFLICT DO NOTHING")
                        .param("id", id)
                        .param("type", type)
                        .update()
                == 1;
    }
}
