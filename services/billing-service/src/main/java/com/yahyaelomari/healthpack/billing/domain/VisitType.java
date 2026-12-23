package com.yahyaelomari.healthpack.billing.domain;

/** What kind of visit it was, as clinical-service says. The price of the visit depends on it. */
public enum VisitType {
    AMBULATORY,
    EMERGENCY,
    INPATIENT,
    VIRTUAL
}
