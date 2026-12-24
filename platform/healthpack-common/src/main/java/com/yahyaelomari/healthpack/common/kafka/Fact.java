package com.yahyaelomari.healthpack.common.kafka;

import java.time.DateTimeException;
import java.time.Instant;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Something that happened in another service, as its reader gets it. {@code EventOutbox} is the side that writes it, and
 * docs/adr/0012-facts-in-kafka.md explains the format.
 *
 * @param id the same when the same fact arrives a second time
 * @param subject the record it happened to
 * @param correlationId of the request that caused it, or null
 * @param data more IDs, which depend on the type
 */
public record Fact(UUID id, String type, UUID subject, Instant time, String correlationId, JsonNode data) {

    static Fact read(String text) {
        JsonNode event;
        try {
            event = JsonMapper.shared().readTree(text);
        } catch (JacksonException | IllegalArgumentException _) {
            throw new UnreadableFactException("it is not JSON");
        }
        return new Fact(
                idIn(event, "id"),
                textIn(event, "type"),
                idIn(event, "subject"),
                timeIn(event, "time"),
                event.path("correlationid").isString() ? textIn(event, "correlationid") : null,
                event.path("data"));
    }

    /**
     * An ID from the data, such as {@code patientId}.
     *
     * @throws UnreadableFactException when there is none
     */
    public UUID idOf(String name) {
        return idIn(data, name);
    }

    private static UUID idIn(JsonNode node, String field) {
        try {
            return UUID.fromString(textIn(node, field));
        } catch (IllegalArgumentException _) {
            throw new UnreadableFactException(field + " is no ID");
        }
    }

    private static Instant timeIn(JsonNode node, String field) {
        try {
            return Instant.parse(textIn(node, field));
        } catch (DateTimeException _) {
            throw new UnreadableFactException(field + " is no time");
        }
    }

    private static String textIn(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isString()) {
            throw new UnreadableFactException("it has no " + field);
        }
        return value.stringValue();
    }
}
