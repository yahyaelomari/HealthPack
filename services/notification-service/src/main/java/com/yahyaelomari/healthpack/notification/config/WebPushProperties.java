package com.yahyaelomari.healthpack.notification.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.net.URI;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Messages in the browser. They are off until there is a key pair; scripts/vapid-keys.sh makes one.
 *
 * @param publicKey what the browser needs to subscribe
 * @param privateKey proves to the push services that a message is ours
 * @param subject where a push service can write to when something is wrong
 * @param services the push services of the browsers' makers. A name that starts with a dot stands for
 *     everything below it
 */
@Validated
@ConfigurationProperties("healthpack.notification.web-push")
public record WebPushProperties(
        String publicKey,
        String privateKey,
        @NotBlank String subject,
        @NotEmpty List<String> services) {

    public boolean isOn() {
        return publicKey != null && !publicKey.isBlank() && privateKey != null && !privateKey.isBlank();
    }

    /**
     * The address of a subscription comes from the caller, and this service sends requests to it. Without
     * this check anybody could make it call machines that only this network can reach.
     */
    public boolean isPushService(String endpoint) {
        URI address;
        try {
            address = URI.create(endpoint);
        } catch (IllegalArgumentException e) {
            return false;
        }
        String host = address.getHost();
        return "https".equals(address.getScheme())
                && host != null
                && address.getUserInfo() == null
                && (address.getPort() == -1 || address.getPort() == 443)
                && services.stream()
                        .anyMatch(known -> known.startsWith(".") ? host.endsWith(known) : host.equals(known));
    }
}
