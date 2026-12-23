package com.yahyaelomari.healthpack.common.security;

/** The realm roles in infra/keycloak/healthpack-realm.json, as {@code hasRole(...)} expects them. */
public final class Roles {

    /** Reads and changes only what belongs to their own patient record. */
    public static final String PATIENT = "PATIENT";

    /** Treats patients: the only role that writes clinical data. */
    public static final String PRACTITIONER = "PRACTITIONER";

    /** Runs the clinic: registrations, appointments and staff, but no clinical data. */
    public static final String ADMIN = "ADMIN";

    /** Hands out what a practitioner prescribed, and sees prescriptions only. */
    public static final String PHARMACIST = "PHARMACIST";

    /** The computer of a laboratory, never a person: reads what it has to measure and reports the results. */
    public static final String LAB = "LAB";

    /** Another HealthPack service, never a person: the only role the gRPC servers accept. */
    public static final String SERVICE = "SERVICE";

    private Roles() {}
}
