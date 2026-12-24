package com.yahyaelomari.healthpack.identity.domain;

/** What a patient can allow. A new one needs a line in the check of the table and in identity.proto. */
public enum ConsentScope {
    /** The AI assistant may read the patient's documents to answer questions about them. */
    AI_ASSISTANT
}
