package com.yahyaelomari.healthpack.billing.api.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Without a price: it comes from the price list.
 *
 * @param code from the price list, such as LAB-DRAW
 */
public record AddLineRequest(
        @NotBlank @Size(max = 32) String code,
        @NotNull @Min(1) @Max(999) Integer quantity) {}
