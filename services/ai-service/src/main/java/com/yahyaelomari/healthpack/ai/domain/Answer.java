package com.yahyaelomari.healthpack.ai.domain;

import jakarta.annotation.Nullable;
import java.util.List;

/**
 * A complete answer.
 *
 * @param model null when none was asked
 * @param cacheReadTokens the part of the instructions that Claude still knew from an earlier question, which costs a
 *     tenth. They aren't in {@code inputTokens}
 */
public record Answer(
        String text,
        List<Citation> citations,
        @Nullable String model,
        int inputTokens,
        int cacheReadTokens,
        int outputTokens) {

    /** Without the text, because a record would print it. */
    @Override
    public String toString() {
        return "Answer[model=" + model + ", citations=" + citations.size() + "]";
    }
}
