package com.yahyaelomari.healthpack.document.exception;

import java.util.UUID;

/** The storage answers, but it hasn't the file that was once put there. Asking again doesn't help. */
public class UnusableFileException extends RuntimeException {

    public UnusableFileException(UUID documentId, String problem) {
        super("The file of document " + documentId + " " + problem);
    }
}
