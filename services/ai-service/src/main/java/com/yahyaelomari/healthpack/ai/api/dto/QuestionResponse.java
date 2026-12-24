package com.yahyaelomari.healthpack.ai.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A question and its answer, both without names and other personal details.
 *
 * @param citations where the statements come from. Empty when the documents held nothing about it
 */
public record QuestionResponse(
        UUID id, String question, String answer, List<CitationResponse> citations, Instant askedAt) {

    /**
     * @param page the first one is 1
     * @param quote the words that the answer rests on
     */
    public record CitationResponse(UUID documentId, int page, String quote) {}
}
