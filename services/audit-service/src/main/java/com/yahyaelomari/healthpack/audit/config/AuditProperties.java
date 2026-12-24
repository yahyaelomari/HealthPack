package com.yahyaelomari.healthpack.audit.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param key for the hashes of the chain. Without it the log can't be verified, so keep it as long as the log
 * @param topicPattern which topics are audited
 * @param verificationCron when the whole log is checked
 */
@Validated
@ConfigurationProperties("healthpack.audit")
public record AuditProperties(
        @NotBlank @Size(min = 32) String key,
        @NotBlank String topicPattern,
        @NotBlank String verificationCron) {

    /** Without the key, because settings end up in logs. */
    @Override
    public String toString() {
        return "AuditProperties[topicPattern=" + topicPattern + ", verificationCron=" + verificationCron + "]";
    }
}
