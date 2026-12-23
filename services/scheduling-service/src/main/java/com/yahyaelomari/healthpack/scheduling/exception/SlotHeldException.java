package com.yahyaelomari.healthpack.scheduling.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** Someone else is booking this slot right now. Unlike a booked slot, it may be free again in two minutes. */
public class SlotHeldException extends ProblemException {

    public SlotHeldException() {
        super(HttpStatus.CONFLICT, "Someone else is booking this slot right now");
    }
}
