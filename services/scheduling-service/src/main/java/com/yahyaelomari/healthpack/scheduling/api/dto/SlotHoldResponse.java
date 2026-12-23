package com.yahyaelomari.healthpack.scheduling.api.dto;

import java.time.Instant;
import java.util.UUID;

/** The slot is kept for the caller until {@code expiresAt}; the form can count down to it. */
public record SlotHoldResponse(UUID practitionerId, Instant slotStart, Instant slotEnd, Instant expiresAt) {}
