package com.yahyaelomari.healthpack.chat.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Why the assistant gave no answer. The web app has a text for each. */
public enum FailureReason {

    /** The patient hasn't allowed the assistant to read their documents, or took it back. */
    @JsonProperty("consent-needed")
    CONSENT_NEEDED,

    /** Enough questions for today. */
    @JsonProperty("limit-reached")
    LIMIT_REACHED,

    /** Something is down, or the answer broke off. Asking again later can help. */
    @JsonProperty("unavailable")
    UNAVAILABLE
}
