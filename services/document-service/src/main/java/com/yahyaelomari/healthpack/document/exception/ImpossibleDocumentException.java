package com.yahyaelomari.healthpack.document.exception;

/** A command that will never work, however often it is tried. The text goes to the log: IDs only. */
public class ImpossibleDocumentException extends RuntimeException {

    public ImpossibleDocumentException(String why) {
        super(why);
    }
}
