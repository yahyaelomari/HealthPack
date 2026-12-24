package com.yahyaelomari.healthpack.bff.api.dto;

/** What a visit page looks up. Not INGREDIENT, which terminology-service has too: nobody can prescribe one. */
public enum ConceptCategory {
    DIAGNOSIS,
    MEASUREMENT,
    PANEL,
    DRUG
}
