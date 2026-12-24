package com.yahyaelomari.healthpack.bff.api.dto;

import jakarta.annotation.Nullable;
import java.util.UUID;

/** The records behind a login. Each is null when nobody linked one, or when the role for it is missing. */
public record Me(@Nullable UUID patientId, @Nullable UUID practitionerId) {}
