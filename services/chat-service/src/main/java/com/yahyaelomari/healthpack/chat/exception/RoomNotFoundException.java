package com.yahyaelomari.healthpack.chat.exception;

import com.yahyaelomari.healthpack.common.error.ProblemException;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/** There is no such room, or the caller isn't in it. The answer is the same, so nobody finds out which IDs exist. */
public class RoomNotFoundException extends ProblemException {

    public RoomNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, "Chat room " + id + " not found");
    }
}
