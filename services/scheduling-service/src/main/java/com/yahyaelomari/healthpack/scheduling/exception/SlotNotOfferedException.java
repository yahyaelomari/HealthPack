package com.yahyaelomari.healthpack.scheduling.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** The time asked for isn't in the practitioner's hours, or doesn't line up with a slot. */
public class SlotNotOfferedException extends ProblemException {

    public SlotNotOfferedException() {
        super(HttpStatus.CONFLICT, "This is not one of the practitioner's bookable slots");
    }
}
