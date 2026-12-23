package com.yahyaelomari.healthpack.notification.service;

/** An email that is ready to go, in both forms a mail program may show. */
public record Email(String subject, String text, String html) {}
