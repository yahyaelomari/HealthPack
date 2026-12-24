package com.yahyaelomari.healthpack.chat.exception;

import com.yahyaelomari.healthpack.chat.domain.FailureReason;
import lombok.Getter;

/** The assistant refused a question, or its answer broke off. The patient learns it from a frame, not from a request. */
@Getter
public class NoAnswerException extends RuntimeException {

    private final FailureReason reason;

    public NoAnswerException(FailureReason reason, Throwable cause) {
        super("No answer: " + reason, cause);
        this.reason = reason;
    }
}
