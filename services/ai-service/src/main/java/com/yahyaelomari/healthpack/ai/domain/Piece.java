package com.yahyaelomari.healthpack.ai.domain;

import java.util.UUID;

/**
 * A part of a document, as the assistant reads it: without names and other identifiers.
 *
 * @param page the first one is 1
 */
public record Piece(UUID documentId, int page, String text) {}
