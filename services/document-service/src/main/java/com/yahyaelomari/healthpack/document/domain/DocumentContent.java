package com.yahyaelomari.healthpack.document.domain;

/** The part of a document that its sender knows. One record per {@link DocumentType}. */
public sealed interface DocumentContent permits AppointmentConfirmation {}
