package com.yahyaelomari.healthpack.terminology.domain;

/** A code only means something together with its system. */
public record CodeRef(CodeSystem system, String code) {}
