package com.yahyaelomari.healthpack.pharmacy.domain;

/** How bad it is to take two drugs together, the worst first. */
public enum Severity {
    /** Never together. It takes a written reason to prescribe it anyway. */
    CONTRAINDICATED,
    /** Can do lasting harm. */
    MAJOR,
    /** Can make a condition worse, or a drug work less well. */
    MODERATE
}
