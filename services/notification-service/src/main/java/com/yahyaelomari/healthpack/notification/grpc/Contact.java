package com.yahyaelomari.healthpack.notification.grpc;

/**
 * Where to reach somebody. It is used and forgotten: never stored, never logged.
 *
 * @param email null when there is none
 * @param phone as it was typed, or null
 * @param doNotContact true for a patient who has died
 */
public record Contact(String email, String phone, boolean doNotContact) {

    /** From a gRPC answer, where a text that is missing is an empty one. */
    static Contact of(String email, String phone, boolean doNotContact) {
        return new Contact(email.isBlank() ? null : email, phone.isBlank() ? null : phone, doNotContact);
    }

    @Override
    public String toString() {
        return "Contact{hidden}";
    }
}
