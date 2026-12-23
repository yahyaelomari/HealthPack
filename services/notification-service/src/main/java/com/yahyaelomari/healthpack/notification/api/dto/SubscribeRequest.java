package com.yahyaelomari.healthpack.notification.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** The browser's own {@code PushSubscription.toJSON()}, plus whose browser it is. */
public record SubscribeRequest(
        @NotNull UUID patientId,

        @NotBlank @Size(max = 2000) @Schema(example = "https://fcm.googleapis.com/fcm/send/example")
        String endpoint,

        @NotNull @Valid Keys keys) {

    /** An uncompressed P-256 point and 16 random bytes, both as base64url. */
    public record Keys(
            @NotNull @Pattern(regexp = "B[A-Za-z0-9_-]{86}=?", message = "is not a public key")
            String p256dh,

            @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{22}(==)?", message = "is not a secret of 16 bytes")
            String auth) {

        @Override
        public String toString() {
            return "Keys{hidden}";
        }
    }
}
