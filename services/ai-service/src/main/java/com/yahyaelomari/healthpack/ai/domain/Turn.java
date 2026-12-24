package com.yahyaelomari.healthpack.ai.domain;

/** Something that was said before the question. */
public record Turn(Speaker speaker, String text) {

    public enum Speaker {
        PATIENT,
        ASSISTANT
    }
}
