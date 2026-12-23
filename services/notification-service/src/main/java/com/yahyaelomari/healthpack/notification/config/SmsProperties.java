package com.yahyaelomari.healthpack.notification.config;

import jakarta.validation.constraints.NotNull;
import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Text messages through Twilio. They are off until there is an account.
 *
 * @param from the number or sender name they come from
 */
@Validated
@ConfigurationProperties("healthpack.notification.sms")
public record SmsProperties(@NotNull URI url, String accountSid, String authToken, String from) {

    public boolean isOn() {
        return hasText(accountSid) && hasText(authToken) && hasText(from);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    @Override
    public String toString() {
        return "SmsProperties{on=" + isOn() + "}"; // the token is a secret
    }
}
