package com.yahyaelomari.healthpack.chat.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/** The room has no such message. */
public class MessageNotFoundException extends ProblemException {

    public MessageNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "Message " + id + " not found in this chat");
    }
}
