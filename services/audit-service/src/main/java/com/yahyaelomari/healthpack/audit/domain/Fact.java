package com.yahyaelomari.healthpack.audit.domain;

import com.yahyaelomari.healthpack.audit.exception.UnreadableFactException;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Something that happened in another service, as docs/adr/0012-facts-in-kafka.md describes it. */
public record Fact(
        UUID id,
        String source,
        String type,
        UUID subject,
        UUID patientId,
        String actor,
        String correlationId,
        Instant occurredAt,
        String text) {

    /** @throws UnreadableFactException when the text is no such fact, however often one tries */
    public static Fact read(JsonMapper json, String text) {
        try {
            JsonNode event = json.readTree(text);
            String patient = optional(event.at("/data/patientId"));
            return new Fact(
                    UUID.fromString(required(event, "id")),
                    required(event, "source"),
                    required(event, "type"),
                    UUID.fromString(required(event, "subject")),
                    patient == null ? null : UUID.fromString(patient),
                    optional(event.path("actor")),
                    optional(event.path("correlationid")),
                    Instant.parse(required(event, "time")),
                    text);
        } catch (JacksonException | IllegalArgumentException | DateTimeException e) {
            throw new UnreadableFactException(e);
        }
    }

    private static String required(JsonNode event, String field) {
        String value = optional(event.path(field));
        if (value == null) {
            throw new IllegalArgumentException("no " + field);
        }
        return value;
    }

    private static String optional(JsonNode value) {
        return value.isString() ? value.stringValue() : null;
    }
}
