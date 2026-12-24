package com.yahyaelomari.healthpack.identity.api.dto;

import com.yahyaelomari.healthpack.identity.domain.Consent;
import com.yahyaelomari.healthpack.identity.domain.ConsentScope;
import jakarta.annotation.Nullable;
import java.time.Instant;

/**
 * Whether the patient allows something now.
 *
 * @param since when the patient allowed it or took it back. Null when they never allowed it
 */
public record ConsentStateResponse(
        ConsentScope scope, boolean granted, @Nullable Instant since) {

    public static ConsentStateResponse of(Consent latest) {
        return latest.isOpen()
                ? new ConsentStateResponse(latest.getScope(), true, latest.getGrantedAt())
                : new ConsentStateResponse(latest.getScope(), false, latest.getWithdrawnAt());
    }

    public static ConsentStateResponse neverGranted(ConsentScope scope) {
        return new ConsentStateResponse(scope, false, null);
    }
}
