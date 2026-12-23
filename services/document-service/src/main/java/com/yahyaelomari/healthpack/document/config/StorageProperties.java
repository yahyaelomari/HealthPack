package com.yahyaelomari.healthpack.document.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Where the files are kept: any server that speaks the S3 protocol.
 *
 * @param pathStyleAccess the bucket is in the path and not in the host name. MinIO needs it, Amazon doesn't
 */
@Validated
@ConfigurationProperties("healthpack.storage")
public record StorageProperties(
        @NotNull URI endpoint,
        @NotBlank String region,
        @NotBlank String bucket,
        @NotBlank String accessKey,
        @NotBlank String secretKey,
        boolean pathStyleAccess) {

    @Override
    public String toString() {
        return "StorageProperties{endpoint=" + endpoint + ", bucket=" + bucket + "}"; // the keys are secret
    }
}
