package com.yahyaelomari.healthpack.ai.domain;

import java.util.List;
import java.util.UUID;

/**
 * @param id the same for every try of one question
 * @param before what was said before, oldest first
 */
public record Question(UUID id, UUID patientId, String text, List<Turn> before) {

    /** Without the text, because a record would print it. */
    @Override
    public String toString() {
        return "Question[id=" + id + ", patientId=" + patientId + "]";
    }
}
