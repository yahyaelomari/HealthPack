package com.yahyaelomari.healthpack.scheduling.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** Two rules of one practitioner overlap: {@code no_overlapping_hours} refused them. */
public class OverlappingHoursException extends ProblemException {

    public OverlappingHoursException() {
        super(HttpStatus.BAD_REQUEST, "Two of these working hours overlap on the same day");
    }
}
