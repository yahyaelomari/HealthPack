package com.yahyaelomari.healthpack.notification.exception;

/** The other side didn't take the message. Its answer can quote an address, so only the status is kept. */
public class ChannelFailedException extends RuntimeException {

    public ChannelFailedException(int status) {
        super("answered with status " + status);
    }

    public ChannelFailedException(Throwable cause) {
        super("could not be reached", cause);
    }
}
