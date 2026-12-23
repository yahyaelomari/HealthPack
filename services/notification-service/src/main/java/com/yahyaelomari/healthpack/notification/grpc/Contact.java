package com.yahyaelomari.healthpack.notification.grpc;

/**
 * Where to reach a patient. It is used and forgotten: never stored, never logged.
 *
 * @param email null when there is none
 * @param doNotContact true for a patient who has died
 */
public record Contact(String email, boolean doNotContact) {

    @Override
    public String toString() {
        return "Contact{hidden}";
    }
}
