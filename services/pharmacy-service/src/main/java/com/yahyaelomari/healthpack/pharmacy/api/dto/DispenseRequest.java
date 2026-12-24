package com.yahyaelomari.healthpack.pharmacy.api.dto;

import jakarta.annotation.Nullable;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * @param version the one of the prescription that the pharmacist saw. If somebody changed it since then, nothing is
 *     handed out
 * @param quantity when it is less than what was prescribed. Without it, everything is handed out
 */
public record DispenseRequest(
        @NotNull @Min(0) Long version,
        @Nullable @Min(1) @Max(1000) Integer quantity) {}
