package com.yahyaelomari.healthpack.pharmacy.api.dto;

import jakarta.annotation.Nullable;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Set;
import java.util.UUID;

/**
 * The patient and the practitioner aren't part of it: they are those of the visit, so a prescription can't end up with
 * someone else.
 *
 * @param code RxNorm, a drug with its strength and form, such as 855332 (warfarin sodium 5 MG Oral Tablet)
 * @param dosage how to take it, such as "1 tablet each evening"
 * @param quantity how much is handed out at once, such as 30 tablets
 * @param daysSupply how many days that lasts, such as 30. Until then the patient counts as taking it
 * @param refills how often it can be handed out again after the first time
 * @param overrideReason why the drug is needed although it must not be taken together with another one of the patient.
 *     It is only kept if there is such a drug
 * @param overrideDrugs RxNorm, those other drugs. The reason counts for them and for no other one: what somebody else
 *     prescribed meanwhile stops the prescription again
 */
public record IssuePrescriptionRequest(
        @NotNull UUID encounterId,
        @NotBlank @Size(max = 32) String code,
        @NotBlank @Size(max = 500) String dosage,
        @NotNull @Min(1) @Max(1000) Integer quantity,
        @NotNull @Min(1) @Max(365) Integer daysSupply,
        @NotNull @Min(0) @Max(12) Integer refills,
        @Nullable @Size(max = 500) String overrideReason,
        @Nullable @Size(max = 50) Set<@NotBlank @Size(max = 32) String> overrideDrugs) {}
