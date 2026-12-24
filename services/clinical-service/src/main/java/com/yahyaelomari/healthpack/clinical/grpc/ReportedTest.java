package com.yahyaelomari.healthpack.clinical.grpc;

import com.yahyaelomari.healthpack.clinical.domain.LabOutcome;

/**
 * What lab-service says about an order that has its results.
 *
 * @param code LOINC
 * @param display its official text
 * @param outcome null when nobody can say
 */
public record ReportedTest(String code, String display, LabOutcome outcome) {}
