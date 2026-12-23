package com.yahyaelomari.healthpack.notification.exception;

/** The service that knows the address is down or too slow. Trying again later helps. */
public class ContactUnavailableException extends RuntimeException {

    public ContactUnavailableException(String service, Throwable cause) {
        super(service + " is not answering", cause);
    }
}
