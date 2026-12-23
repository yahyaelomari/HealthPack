package com.yahyaelomari.healthpack.document.domain;

/**
 * Who a document is about, as patient-service knows them at the moment it is made.
 *
 * @param mrn the patient's number at the clinic, because two people can share a name
 */
public record PatientName(String fullName, String mrn) {

    @Override
    public String toString() {
        return "PatientName"; // patient data stays out of the logs
    }
}
