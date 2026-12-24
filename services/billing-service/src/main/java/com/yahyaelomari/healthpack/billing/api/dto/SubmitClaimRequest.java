package com.yahyaelomari.healthpack.billing.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** @param memberNumber the patient's number at the insurer */
public record SubmitClaimRequest(
        @NotBlank @Size(max = 200) String insurer,
        @NotBlank @Size(max = 64) String memberNumber) {

    /** Without the number, so that it can't end up in a log. */
    @Override
    public String toString() {
        return "SubmitClaimRequest[insurer=" + insurer + "]";
    }
}
