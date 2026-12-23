package com.yahyaelomari.healthpack.chat.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** The login doesn't stand for a record that this needs. */
public class NoRecordException extends ProblemException {

    private NoRecordException(String detail) {
        super(HttpStatus.FORBIDDEN, detail);
    }

    public static NoRecordException ofPatient() {
        return new NoRecordException("Your login isn't linked to a patient record. The clinic can do that for you");
    }

    public static NoRecordException ofPractitioner() {
        return new NoRecordException("Your login isn't linked to a practitioner. An administrator can do that");
    }

    public static NoRecordException ofAnyone() {
        return new NoRecordException(
                "Your login isn't linked to a patient or a practitioner yet. The clinic can do that for you");
    }
}
