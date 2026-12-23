package com.yahyaelomari.healthpack.audit.api.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * What to look for. Everything can be left out.
 *
 * @param actor the ID of a login
 * @param type such as {@code appointment.cancelled}
 * @param from the first moment that counts
 * @param until the first moment that doesn't count any more
 */
public record AuditCriteria(UUID patientId, String actor, String type, Instant from, Instant until) {}
