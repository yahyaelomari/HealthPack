package com.yahyaelomari.healthpack.bff.api.dto;

import java.util.UUID;

public record Practitioner(UUID id, String fullName, String specialty) {}
