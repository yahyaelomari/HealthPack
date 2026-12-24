package com.yahyaelomari.healthpack.identity.api.dto;

import com.yahyaelomari.healthpack.identity.domain.ConsentScope;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;

/**
 * One time that the patient allowed something.
 *
 * @param withdrawnAt null while they still allow it
 */
public record ConsentResponse(
        UUID id,
        ConsentScope scope,
        Instant grantedAt,
        @Nullable Instant withdrawnAt) {}
