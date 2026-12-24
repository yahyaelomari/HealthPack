package com.yahyaelomari.healthpack.chat.api.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** @param messageId the last message the caller has seen. Everything before it counts as read too */
public record ReadRequest(@NotNull UUID messageId) {}
