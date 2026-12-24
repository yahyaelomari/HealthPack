package com.yahyaelomari.healthpack.pharmacy.api.dto;

import com.yahyaelomari.healthpack.pharmacy.domain.Severity;

/**
 * What two drugs do to each other.
 *
 * @param effect what can happen
 * @param drug the new one
 * @param otherDrug one that the patient already takes
 */
public record InteractionResponse(Severity severity, String effect, InteractingDrug drug, InteractingDrug otherDrug) {

    /**
     * @param code RxNorm
     * @param ingredient what it is in this drug that acts on the other one
     */
    public record InteractingDrug(String code, String display, String ingredient) {}
}
