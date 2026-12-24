package com.yahyaelomari.healthpack.common.outbox;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Facts for every service that wants to know, such as "this appointment was booked". Like {@link Outbox}, but
 * for Kafka: a fact has no receiver, stays in its topic, and can be read again from the start.
 *
 * <p>A fact is stored in the same transaction as the change it is about, and {@link EventRelay} publishes it
 * afterwards. A service that uses it names its topics in {@code healthpack.events.topics} and creates the table
 * {@code outbox_event} in its own migration.
 */
public class EventOutbox {

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Clock clock = Clock.systemUTC();
    private final String source;
    private final Set<String> topics;

    EventOutbox(JdbcClient jdbc, JsonMapper json, String source, Set<String> topics) {
        this.jdbc = jdbc;
        this.json = json;
        this.source = source;
        this.topics = Set.copyOf(topics);
    }

    /**
     * Outside a transaction this fails, because the fact would no longer be tied to any change.
     *
     * @param topic one of the service's own topics. All facts about one kind of record share a topic
     * @param type what happened, in the past tense, such as {@code appointment.booked}
     * @param subject the record it happened to. Facts about the same record are read in the order they happened
     * @param data sent as JSON. IDs are fine, patient data is not: facts are kept, and any service can read them
     * @return the fact's ID, by which a reader recognises one it already handled
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID add(String topic, String type, UUID subject, Object data) {
        if (!topics.contains(topic)) {
            throw new IllegalArgumentException("healthpack.events.topics does not name " + topic);
        }
        UUID id = UUID.randomUUID();
        // PostgreSQL keeps microseconds, and so do the records this time is compared with
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        Event event = Event.of(id, source, type, subject, now, CorrelationId.current(), actor(), data);
        jdbc.sql("""
                        INSERT INTO outbox_event (topic, subject, event)
                        VALUES (:topic, :subject, CAST(:event AS jsonb))""")
                .param("topic", topic)
                .param("subject", subject)
                .param("event", json.writeValueAsString(event))
                .update();
        return id;
    }

    /** Whose request caused it: the ID of a login, never a name. Null when a scheduled job did. */
    private static String actor() {
        return SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken login
                ? login.getToken().getSubject()
                : null;
    }
}
