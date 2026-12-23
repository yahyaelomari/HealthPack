package com.yahyaelomari.healthpack.notification.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import org.springframework.http.HttpStatus;

/** Nobody has set up a key pair here, so a browser can't subscribe. The web app then hides the switch. */
public class PushIsOffException extends ProblemException {

    public PushIsOffException() {
        super(HttpStatus.NOT_FOUND, "Messages in the browser are not set up here");
    }
}
