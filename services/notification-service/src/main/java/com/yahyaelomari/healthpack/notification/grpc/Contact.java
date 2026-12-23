package com.yahyaelomari.healthpack.notification.grpc;

/**
 * Where to reach a patient. It is used and forgotten: never stored, never logged.
 *
 * @param email null when there is none
 * @param phone as the patient typed it, or null
 * @param doNotContact true for a patient who has died
 */
public record Contact(String email, String phone, boolean doNotContact) {

    @Override
    public String toString() {
        return "Contact{hidden}";
    }
}
