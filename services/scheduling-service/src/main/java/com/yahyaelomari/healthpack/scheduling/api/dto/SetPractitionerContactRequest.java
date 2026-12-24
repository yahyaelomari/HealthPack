package com.yahyaelomari.healthpack.scheduling.api.dto;

import jakarta.annotation.Nullable;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** @param phone null for someone who wants no text messages */
public record SetPractitionerContactRequest(
        @NotBlank @Email @Size(max = 254) String email,

        @Nullable
        @Pattern(
                regexp = "\\+[1-9][0-9 ().-]{6,30}",
                message = "must start with the country code, such as +33 6 12 34 56 78")
        String phone) {}
