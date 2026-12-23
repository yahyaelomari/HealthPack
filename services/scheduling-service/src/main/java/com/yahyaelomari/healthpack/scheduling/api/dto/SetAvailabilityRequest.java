package com.yahyaelomari.healthpack.scheduling.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The whole week at once, replacing what was there. An empty list means: takes no appointments. */
public record SetAvailabilityRequest(
        @NotNull @Size(max = 50) List<@NotNull @Valid WorkingHours> hours) {}
