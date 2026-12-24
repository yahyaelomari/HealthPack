package com.yahyaelomari.healthpack.chat.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * The same over REST and over a live connection.
 *
 * @param body plain text. Whoever shows it must not read it as HTML
 * @param clientId a new random ID for each message. When the app sends a message again because it got no answer, it
 *     uses the same one, and the message is there once
 */
public record SendMessageRequest(
        @NotBlank
        @Size(max = 4000)
        // PostgreSQL can't store it
        @Pattern(regexp = "[^\\x00]*", message = "must not contain the null character")
        String body,

        @NotNull UUID clientId) {}
