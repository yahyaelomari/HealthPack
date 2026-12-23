package com.yahyaelomari.healthpack.terminology.domain;

/**
 * Two drugs that act on each other.
 *
 * @param drugA one of the codes that were asked about
 * @param drugB another of them
 * @param ingredientA what it is in the first drug, as a name
 * @param ingredientB what it is in the second
 */
public record Interaction(
        String drugA, String drugB, String ingredientA, String ingredientB, Severity severity, String effect) {}
