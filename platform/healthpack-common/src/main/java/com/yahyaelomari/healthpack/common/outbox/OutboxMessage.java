package com.yahyaelomari.healthpack.common.outbox;

import java.time.Instant;
import java.util.UUID;

/** One waiting row. The position is the order the messages were stored in, and the order they are sent in. */
record OutboxMessage(
        long position, UUID id, String queue, String type, String data, String correlationId, Instant createdAt) {}
