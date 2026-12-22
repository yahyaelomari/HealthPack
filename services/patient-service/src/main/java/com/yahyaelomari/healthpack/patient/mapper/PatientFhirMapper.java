package com.yahyaelomari.healthpack.patient.mapper;

import com.yahyaelomari.healthpack.patient.domain.Address;
import com.yahyaelomari.healthpack.patient.domain.ContactInfo;
import com.yahyaelomari.healthpack.patient.domain.Gender;
import com.yahyaelomari.healthpack.patient.domain.PatientStatus;
import java.util.List;
import org.hl7.fhir.r4.model.ContactPoint.ContactPointSystem;
import org.hl7.fhir.r4.model.Enumerations.AdministrativeGender;
import org.hl7.fhir.r4.model.HumanName.NameUse;
import org.hl7.fhir.r4.model.Identifier.IdentifierUse;
import org.springframework.stereotype.Component;

@Component
public class PatientFhirMapper {

    public org.hl7.fhir.r4.model.Patient toFhir(com.yahyaelomari.healthpack.patient.domain.Patient patient) {
        org.hl7.fhir.r4.model.Patient resource = new org.hl7.fhir.r4.model.Patient();
        if (patient.getId() != null) {
            resource.setId(patient.getId().toString());
        }

        if (hasText(patient.getMrn())) {
            resource.addIdentifier()
                    .setSystem("urn:healthpack:mrn")
                    .setValue(patient.getMrn())
                    .setUse(IdentifierUse.OFFICIAL);
        }

        if (hasText(patient.getFirstName()) || hasText(patient.getLastName())) {
            var name = resource.addName().setUse(NameUse.OFFICIAL);
            if (hasText(patient.getLastName())) {
                name.setFamily(patient.getLastName());
            }
            if (hasText(patient.getFirstName())) {
                name.setGiven(List.of(new org.hl7.fhir.r4.model.StringType(patient.getFirstName())));
            }
        }

        Gender gender = patient.getGender();
        if (gender != null) {
            resource.setGender(AdministrativeGender.fromCode(gender.fhirCode()));
        }

        if (patient.getBirthDate() != null) {
            resource.setBirthDateElement(
                    new org.hl7.fhir.r4.model.DateType(patient.getBirthDate().toString()));
        }

        resource.setActive(patient.getStatus() == PatientStatus.ACTIVE);

        if (patient.getDeceasedDate() != null) {
            resource.setDeceased(new org.hl7.fhir.r4.model.DateTimeType(
                    patient.getDeceasedDate().toString()));
        }

        ContactInfo contact = patient.getContact();
        if (contact != null) {
            if (hasText(contact.getEmail())) {
                resource.addTelecom().setSystem(ContactPointSystem.EMAIL).setValue(contact.getEmail());
            }
            if (hasText(contact.getPhone())) {
                resource.addTelecom().setSystem(ContactPointSystem.PHONE).setValue(contact.getPhone());
            }
            addAddress(resource, contact.getAddress());
        }

        return resource;
    }

    private void addAddress(org.hl7.fhir.r4.model.Patient patient, Address source) {
        if (source == null
                || !hasText(source.getLine1())
                        && !hasText(source.getLine2())
                        && !hasText(source.getCity())
                        && !hasText(source.getPostalCode())
                        && !hasText(source.getCountryCode())) {
            return;
        }

        var address = patient.addAddress();
        if (hasText(source.getLine1())) {
            address.addLine(source.getLine1());
        }
        if (hasText(source.getLine2())) {
            address.addLine(source.getLine2());
        }
        if (hasText(source.getCity())) {
            address.setCity(source.getCity());
        }
        if (hasText(source.getPostalCode())) {
            address.setPostalCode(source.getPostalCode());
        }
        if (hasText(source.getCountryCode())) {
            address.setCountry(source.getCountryCode());
        }
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
