package com.yahyaelomari.healthpack.ai.grpc;

import java.util.List;
import java.util.UUID;

/**
 * Some of a patient's documents, oldest first.
 *
 * @param more whether there are others after them
 */
public record DocumentIds(List<UUID> ids, boolean more) {}
