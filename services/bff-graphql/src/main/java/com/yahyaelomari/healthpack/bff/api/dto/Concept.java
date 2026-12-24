package com.yahyaelomari.healthpack.bff.api.dto;

import jakarta.annotation.Nullable;

/** @param unit the usual one of a measurement, or null */
public record Concept(
        String code,
        String display,
        ConceptCategory category,
        @Nullable String unit) {}
