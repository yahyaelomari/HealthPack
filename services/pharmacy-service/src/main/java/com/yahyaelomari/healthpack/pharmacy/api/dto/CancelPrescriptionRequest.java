package com.yahyaelomari.healthpack.pharmacy.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param reason the patient can read it */
public record CancelPrescriptionRequest(
        @NotBlank @Size(max = 500) String reason) {}
