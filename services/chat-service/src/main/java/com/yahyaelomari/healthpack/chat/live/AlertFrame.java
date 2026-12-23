package com.yahyaelomari.healthpack.chat.live;

import java.time.Instant;
import java.util.UUID;

/**
 * A lab value of one of the practitioner's patients is dangerous. Which one needs a look into lab-service.
 *
 * @param id the same when the same alert comes twice
 */
public record AlertFrame(UUID id, UUID labOrderId, UUID patientId, Instant at) {}
