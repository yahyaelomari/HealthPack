package com.yahyaelomari.healthpack.document.domain;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** The documents this service can make. */
@Getter
@RequiredArgsConstructor
public enum DocumentType {
    APPOINTMENT_CONFIRMATION("appointment-confirmation", AppointmentConfirmation.class);

    /** The template in {@code templates/pdf}, and the name of the file a patient downloads. */
    private final String template;

    private final Class<? extends DocumentContent> contentType;
}
