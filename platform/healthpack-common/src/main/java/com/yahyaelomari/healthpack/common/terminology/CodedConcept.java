package com.yahyaelomari.healthpack.common.terminology;

/**
 * An official code and what it means.
 *
 * @param unit the usual one of a measurement, or null
 */
public record CodedConcept(String code, String display, String unit) {}
