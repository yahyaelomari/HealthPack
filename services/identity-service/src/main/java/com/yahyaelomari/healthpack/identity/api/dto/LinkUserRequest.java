package com.yahyaelomari.healthpack.identity.api.dto;

import com.yahyaelomari.healthpack.identity.domain.LinkType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * @param subject the login's ID in Keycloak: the "sub" claim of its tokens
 * @param targetId the patient's or practitioner's ID, depending on the type
 */
public record LinkUserRequest(
        @NotBlank @Size(max = 64) String subject,
        @NotNull LinkType type,
        @NotNull UUID targetId) {}
