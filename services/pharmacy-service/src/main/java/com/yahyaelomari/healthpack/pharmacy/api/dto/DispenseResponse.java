package com.yahyaelomari.healthpack.pharmacy.api.dto;

import java.time.Instant;
import java.util.UUID;

/** @param number 1 is the first time, everything after it is a refill */
public record DispenseResponse(UUID id, UUID prescriptionId, int number, int quantity, Instant dispensedAt) {}
