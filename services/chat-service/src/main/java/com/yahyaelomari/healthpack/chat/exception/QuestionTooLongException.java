package com.yahyaelomari.healthpack.chat.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** The assistant takes less text than a practitioner does. */
public class QuestionTooLongException extends ProblemException {

    public QuestionTooLongException(int most) {
        super(HttpStatus.BAD_REQUEST, "A question to the assistant can have at most " + most + " characters");
    }
}
