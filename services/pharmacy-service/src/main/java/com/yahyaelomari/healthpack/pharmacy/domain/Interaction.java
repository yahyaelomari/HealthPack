package com.yahyaelomari.healthpack.pharmacy.domain;

/**
 * What a new drug and one that the patient already takes do to each other.
 *
 * @param effect what can happen, for a practitioner
 * @param ingredient what it is in the new drug that acts on the other one
 * @param otherCode RxNorm, the drug that the patient already takes
 * @param otherIngredient what it is in that drug
 */
public record Interaction(
        Severity severity, String effect, String ingredient, String otherCode, String otherIngredient) {}
