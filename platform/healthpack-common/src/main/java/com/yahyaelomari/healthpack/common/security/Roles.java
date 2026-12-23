package com.yahyaelomari.healthpack.common.security;

/** The realm roles in infra/keycloak/healthpack-realm.json, as {@code hasRole(...)} expects them. */
public final class Roles {

    /** Reads and changes only what belongs to their own patient record. */
    public static final String PATIENT = "PATIENT";

    /** Treats patients: the only role that writes clinical data. */
    public static final String PRACTITIONER = "PRACTITIONER";

    /** Runs the clinic: registrations, appointments and staff, but no clinical data. */
    public static final String ADMIN = "ADMIN";

    /** Another HealthPack service, never a person: the only role the gRPC servers accept. */
    public static final String SERVICE = "SERVICE";

    private Roles() {}
}
