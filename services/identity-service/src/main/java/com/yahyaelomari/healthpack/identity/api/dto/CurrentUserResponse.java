package com.yahyaelomari.healthpack.identity.api.dto;

import jakarta.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/** Who the caller is. An ID is null when the login has no link of that type. */
public record CurrentUserResponse(
        String subject, String username, List<String> roles, @Nullable UUID patientId, @Nullable UUID practitionerId) {}
