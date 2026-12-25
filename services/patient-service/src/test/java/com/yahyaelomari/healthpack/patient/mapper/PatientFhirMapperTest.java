package com.yahyaelomari.healthpack.patient.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.patient.domain.Address;
import com.yahyaelomari.healthpack.patient.domain.ContactInfo;
import com.yahyaelomari.healthpack.patient.domain.Gender;
import com.yahyaelomari.healthpack.patient.domain.Patient;
import com.yahyaelomari.healthpack.patient.domain.PatientStatus;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PatientFhirMapperTest {

    private final PatientFhirMapper mapper = new PatientFhirMapper();

    @Test
    void mapsIdWhenPresent() {
        UUID id = UUID.randomUUID();
        var patient = minimalPatient().build();
        setId(patient, id);

        var resource = mapper.toFhir(patient);

        assertThat(resource.getIdElement().getIdPart()).isEqualTo(id.toString());
    }

    @Test
    void mapsIdNullWhenNotSet() {
        var patient = minimalPatient().build();
        // id is null by default

        var resource = mapper.toFhir(patient);

        assertThat(resource.getIdElement().getIdPart()).isNull();
    }

    @Test
    void mapsMrnAsOfficialIdentifierWithSystem() {
        var patient = minimalPatient().mrn("P-2026-000001").build();

        var resource = mapper.toFhir(patient);

        var identifiers = resource.getIdentifier();
        assertThat(identifiers).hasSize(1);
        var id = identifiers.get(0);
        assertThat(id.getSystem()).isEqualTo("urn:healthpack:mrn");
        assertThat(id.getValue()).isEqualTo("P-2026-000001");
        assertThat(id.getUse()).isEqualTo(org.hl7.fhir.r4.model.Identifier.IdentifierUse.OFFICIAL);
    }

    @Test
    void mapsNameFamilyAndGivenAsOfficial() {
        var patient = minimalPatient().firstName("John").lastName("Doe").build();

        var resource = mapper.toFhir(patient);

        assertThat(resource.getName()).hasSize(1);
        var name = resource.getName().get(0);
        assertThat(name.getUse()).isEqualTo(org.hl7.fhir.r4.model.HumanName.NameUse.OFFICIAL);
        assertThat(name.getFamily()).isEqualTo("Doe");
        assertThat(name.getGivenAsSingleString()).isEqualTo("John");
    }

    @Test
    void mapsGender() {
        var patient = minimalPatient().gender(Gender.MALE).build();
        var resource = mapper.toFhir(patient);
        assertThat(resource.getGender()).isEqualTo(org.hl7.fhir.r4.model.Enumerations.AdministrativeGender.MALE);

        patient = minimalPatient().gender(Gender.FEMALE).build();
        resource = mapper.toFhir(patient);
        assertThat(resource.getGender()).isEqualTo(org.hl7.fhir.r4.model.Enumerations.AdministrativeGender.FEMALE);

        patient = minimalPatient().gender(Gender.OTHER).build();
        resource = mapper.toFhir(patient);
        assertThat(resource.getGender()).isEqualTo(org.hl7.fhir.r4.model.Enumerations.AdministrativeGender.OTHER);

        patient = minimalPatient().gender(Gender.UNKNOWN).build();
        resource = mapper.toFhir(patient);
        assertThat(resource.getGender()).isEqualTo(org.hl7.fhir.r4.model.Enumerations.AdministrativeGender.UNKNOWN);
    }

    @Test
    void mapsBirthDateSameCalendarDay() {
        var birthDate = LocalDate.of(1990, 5, 15);
        var patient = minimalPatient().birthDate(birthDate).build();

        var resource = mapper.toFhir(patient);

        assertThat(resource.getBirthDateElement().getValueAsString()).isEqualTo("1990-05-15");
    }

    @Test
    void activeTrueForActiveStatus() {
        var patient = minimalPatient().build(); // default is ACTIVE

        var resource = mapper.toFhir(patient);

        assertThat(resource.getActive()).isTrue();
    }

    @Test
    void activeFalseForInactiveStatus() {
        var patient = minimalPatient().build();
        setField(patient, "status", PatientStatus.INACTIVE);

        var resource = mapper.toFhir(patient);

        assertThat(resource.getActive()).isFalse();
    }

    @Test
    void activeFalseForDeceasedStatus() {
        var patient = minimalPatient().build();
        setField(patient, "status", PatientStatus.DECEASED);

        var resource = mapper.toFhir(patient);

        assertThat(resource.getActive()).isFalse();
    }

    @Test
    void activeFalseForMergedStatus() {
        var patient = minimalPatient().build();
        setField(patient, "status", PatientStatus.MERGED);

        var resource = mapper.toFhir(patient);

        assertThat(resource.getActive()).isFalse();
    }

    @Test
    void mapsDeceasedDateTimeSameDayWhenPresent() {
        var deceasedDate = LocalDate.of(2023, 10, 5);
        var patient = minimalPatient().build();
        setField(patient, "status", PatientStatus.DECEASED);
        setField(patient, "deceasedDate", deceasedDate);

        var resource = mapper.toFhir(patient);

        assertThat(resource.getDeceased()).isNotNull();
        assertThat(resource.getDeceasedDateTimeType().getValueAsString()).isEqualTo("2023-10-05");
    }

    @Test
    void noDeceasedWhenNull() {
        var patient = minimalPatient().build(); // default ACTIVE, deceasedDate is null

        var resource = mapper.toFhir(patient);

        assertThat(resource.getDeceased()).isNull();
    }

    @Test
    void mapsEmailTelecom() {
        var contact = ContactInfo.builder().email("john@example.com").build();
        var patient = minimalPatient().contact(contact).build();

        var resource = mapper.toFhir(patient);

        var telecoms = resource.getTelecom();
        assertThat(telecoms).hasSize(1);
        var telecom = telecoms.get(0);
        assertThat(telecom.getSystem()).isEqualTo(org.hl7.fhir.r4.model.ContactPoint.ContactPointSystem.EMAIL);
        assertThat(telecom.getValue()).isEqualTo("john@example.com");
    }

    @Test
    void mapsPhoneTelecom() {
        var contact = ContactInfo.builder().phone("+1-555-123-4567").build();
        var patient = minimalPatient().contact(contact).build();

        var resource = mapper.toFhir(patient);

        var telecoms = resource.getTelecom();
        assertThat(telecoms).hasSize(1);
        var telecom = telecoms.get(0);
        assertThat(telecom.getSystem()).isEqualTo(org.hl7.fhir.r4.model.ContactPoint.ContactPointSystem.PHONE);
        assertThat(telecom.getValue()).isEqualTo("+1-555-123-4567");
    }

    @Test
    void mapsBothEmailAndPhoneTelecom() {
        var contact = ContactInfo.builder()
                .email("john@example.com")
                .phone("+1-555-123-4567")
                .build();
        var patient = minimalPatient().contact(contact).build();

        var resource = mapper.toFhir(patient);

        var telecoms = resource.getTelecom();
        assertThat(telecoms).hasSize(2);
        var systems = telecoms.stream()
                .map(org.hl7.fhir.r4.model.ContactPoint::getSystem)
                .toList();
        assertThat(systems)
                .containsExactlyInAnyOrder(
                        org.hl7.fhir.r4.model.ContactPoint.ContactPointSystem.EMAIL,
                        org.hl7.fhir.r4.model.ContactPoint.ContactPointSystem.PHONE);
    }

    @Test
    void mapsAddressWithTwoLines() {
        var address = Address.builder()
                .line1("123 Main St")
                .line2("Apt 4B")
                .city("Springfield")
                .postalCode("12345")
                .countryCode("US")
                .build();
        var contact = ContactInfo.builder().address(address).build();
        var patient = minimalPatient().contact(contact).build();

        var resource = mapper.toFhir(patient);

        var addresses = resource.getAddress();
        assertThat(addresses).hasSize(1);
        var addr = addresses.get(0);
        assertThat(addr.getLine()).hasSize(2);
        assertThat(addr.getLine().get(0).getValue()).isEqualTo("123 Main St");
        assertThat(addr.getLine().get(1).getValue()).isEqualTo("Apt 4B");
        assertThat(addr.getCity()).isEqualTo("Springfield");
        assertThat(addr.getPostalCode()).isEqualTo("12345");
        assertThat(addr.getCountry()).isEqualTo("US");
    }

    @Test
    void mapsAddressWithOneLine() {
        var address = Address.builder()
                .line1("123 Main St")
                .city("Springfield")
                .postalCode("12345")
                .countryCode("US")
                .build();
        var contact = ContactInfo.builder().address(address).build();
        var patient = minimalPatient().contact(contact).build();

        var resource = mapper.toFhir(patient);

        var addresses = resource.getAddress();
        assertThat(addresses).hasSize(1);
        var addr = addresses.get(0);
        assertThat(addr.getLine()).hasSize(1);
        assertThat(addr.getLine().get(0).getValue()).isEqualTo("123 Main St");
    }

    @Test
    void nullContactMeansNoTelecomAndNoAddress() {
        var patient = minimalPatient().build();
        setField(patient, "contact", null);

        var resource = mapper.toFhir(patient);

        assertThat(resource.getTelecom()).isEmpty();
        assertThat(resource.getAddress()).isEmpty();
    }

    @Test
    void contactWithOnlyEmailNoAddress() {
        var contact = ContactInfo.builder().email("john@example.com").build();
        var patient = minimalPatient().contact(contact).build();

        var resource = mapper.toFhir(patient);

        assertThat(resource.getTelecom()).hasSize(1);
        assertThat(resource.getAddress()).isEmpty();
    }

    @Test
    void contactWithEmptyAddressObject() {
        var address = Address.builder().build();
        var contact = ContactInfo.builder().address(address).build();
        var patient = minimalPatient().contact(contact).build();

        var resource = mapper.toFhir(patient);

        assertThat(resource.getTelecom()).isEmpty();
        assertThat(resource.getAddress()).isEmpty();
    }

    private Patient.PatientBuilder minimalPatient() {
        return Patient.builder().today(LocalDate.now())
                .mrn("P-2026-000001")
                .firstName("John")
                .lastName("Doe")
                .birthDate(LocalDate.of(1990, 1, 1))
                .gender(Gender.MALE)
                .contact(ContactInfo.builder().email("john@example.com").build());
    }

    private void setId(Patient patient, UUID id) {
        try {
            Field field = Patient.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(patient, id);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void setField(Object target, String fieldName, Object value) {
        try {
            Field field = target.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(target, value);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
