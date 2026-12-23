package com.yahyaelomari.healthpack.audit.support;

import com.yahyaelomari.healthpack.audit.domain.Fact;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/** Invented facts. */
public final class Facts {

    private Facts() {}

    /** @param actor null when a scheduled job did it */
    public static Fact about(UUID patientId, String actor) {
        return of("appointment.booked", "2099-01-05T09:00:00.123456789Z", patientId, actor);
    }

    public static Fact of(String type, String time, UUID patientId, String actor) {
        return Fact.read(JsonMapper.shared(), """
                {"specversion": "1.0", "id": "%s", "source": "scheduling-service", "type": "%s", "subject": "%s",
                 "time": "%s", "actor": %s, "data": {"patientId": "%s"}}""".formatted(
                        UUID.randomUUID(),
                        type,
                        UUID.randomUUID(),
                        time,
                        actor == null ? "null" : '"' + actor + '"',
                        patientId));
    }
}
