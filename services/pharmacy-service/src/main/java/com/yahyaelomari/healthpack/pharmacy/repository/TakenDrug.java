package com.yahyaelomari.healthpack.pharmacy.repository;

import com.yahyaelomari.healthpack.pharmacy.domain.PrescriptionStatus;
import java.util.UUID;

/**
 * A drug that a patient takes at the moment. The same drug is there twice when it was prescribed again before the old
 * supply ended.
 *
 * @param id the prescription
 * @param code RxNorm
 */
public record TakenDrug(UUID id, String code, String display, PrescriptionStatus status) {}
