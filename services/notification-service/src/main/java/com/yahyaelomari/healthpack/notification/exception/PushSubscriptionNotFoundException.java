package com.yahyaelomari.healthpack.notification.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

public class PushSubscriptionNotFoundException extends ProblemException {

    public PushSubscriptionNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "No push subscription found with id " + id);
    }
}
