package com.yahyaelomari.healthpack.notification.exception;

/** Another copy of this command was stored first. Nothing is wrong and nothing is left to do. */
public class AlreadyAcceptedException extends RuntimeException {

    public AlreadyAcceptedException(String dedupeKey, Throwable cause) {
        super("Notification " + dedupeKey + " was already accepted", cause);
    }
}
