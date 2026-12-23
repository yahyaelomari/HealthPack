package com.yahyaelomari.healthpack.lab.api.dto;

import com.yahyaelomari.healthpack.lab.domain.Priority;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * The patient and the practitioner aren't part of it: they are those of the visit, so an order can't end up with
 * someone else.
 *
 * @param code LOINC, a panel such as 58410-2 (complete blood count) or a single test
 */
public record PlaceLabOrderRequest(
        @NotNull UUID encounterId,
        @NotBlank @Size(max = 32) String code,
        @NotNull Priority priority) {}
