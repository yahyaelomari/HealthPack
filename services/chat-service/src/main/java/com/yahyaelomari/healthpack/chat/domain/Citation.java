package com.yahyaelomari.healthpack.chat.domain;

import java.util.UUID;

/**
 * Where a statement of the assistant comes from.
 *
 * @param page the first one is 1
 * @param quote the words it rests on
 */
public record Citation(UUID documentId, int page, String quote) {}
