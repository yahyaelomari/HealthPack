package com.yahyaelomari.healthpack.common.outbox;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

/**
 * What every fact says about itself, in the CloudEvents format (cloudevents.io), so readers and tools know where
 * to look. The names are the standard's; {@code correlationid} and {@code actor} are our two additions.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
record Event(
        String specversion,
        UUID id,
        String source,
        String type,
        UUID subject,
        Instant time,
        String datacontenttype,
        String correlationid,
        String actor,
        Object data) {

    static Event of(
            UUID id,
            String source,
            String type,
            UUID subject,
            Instant time,
            String correlationId,
            String actor,
            Object data) {
        return new Event("1.0", id, source, type, subject, time, "application/json", correlationId, actor, data);
    }
}
