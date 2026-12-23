package com.yahyaelomari.healthpack.document.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** What stands at the top of every document. */
@Validated
@ConfigurationProperties("healthpack.clinic")
public record ClinicProperties(
        @NotBlank String name,
        @NotBlank String address,
        @NotBlank String phone) {}
