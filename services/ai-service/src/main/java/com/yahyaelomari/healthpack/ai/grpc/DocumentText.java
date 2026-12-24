package com.yahyaelomari.healthpack.ai.grpc;

import java.util.List;
import java.util.UUID;

/**
 * @param pages as they are in the document, so with the patient's name in them
 * @param names who else is named in it, such as the practitioner who ordered it
 */
public record DocumentText(UUID patientId, List<String> pages, List<String> names) {

    /** Without the text and the names, because a record would print them. */
    @Override
    public String toString() {
        return "DocumentText[patientId=" + patientId + ", pages=" + pages.size() + "]";
    }
}
