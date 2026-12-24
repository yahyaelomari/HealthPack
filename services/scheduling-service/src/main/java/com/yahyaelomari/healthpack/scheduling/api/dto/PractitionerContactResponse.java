package com.yahyaelomari.healthpack.scheduling.api.dto;

import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import jakarta.annotation.Nullable;

/** Both are null until an administrator has set them. */
public record PractitionerContactResponse(
        @Nullable String email, @Nullable String phone) {

    public static PractitionerContactResponse of(Practitioner practitioner) {
        return new PractitionerContactResponse(practitioner.getEmail(), practitioner.getPhone());
    }
}
