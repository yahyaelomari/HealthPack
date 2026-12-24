package com.yahyaelomari.healthpack.billing.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param reason the patient sees it too, if they have the invoice */
public record VoidInvoiceRequest(@NotBlank @Size(max = 500) String reason) {}
