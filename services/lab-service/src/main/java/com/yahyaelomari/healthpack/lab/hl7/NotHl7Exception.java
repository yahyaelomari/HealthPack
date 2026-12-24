package com.yahyaelomari.healthpack.lab.hl7;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** Not even the header can be read, so there is nothing to put into an HL7 answer. */
public class NotHl7Exception extends ProblemException {

    public NotHl7Exception() {
        super(HttpStatus.BAD_REQUEST, "This is not an HL7 v2 message");
    }
}
