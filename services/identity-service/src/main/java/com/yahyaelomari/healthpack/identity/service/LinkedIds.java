package com.yahyaelomari.healthpack.identity.service;

import java.util.UUID;

/** The records a login stands for; null where it has no link. */
public record LinkedIds(UUID patientId, UUID practitionerId) {}
