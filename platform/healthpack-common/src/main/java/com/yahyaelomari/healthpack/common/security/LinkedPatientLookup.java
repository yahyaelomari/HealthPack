package com.yahyaelomari.healthpack.common.security;

import java.util.Optional;
import java.util.UUID;

/** Finds the patient a login stands for. Empty when nobody linked the login yet. */
@FunctionalInterface
public interface LinkedPatientLookup {

    /** @throws IdentityUnavailableException when there is no answer; never treat that as "no patient" */
    Optional<UUID> patientOf(String subject);
}
