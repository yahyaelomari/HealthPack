package com.yahyaelomari.healthpack.patient.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.common.error.ImpossibleValueException;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class PatientTest {

    private static final LocalDate BIRTH = LocalDate.of(1990, 1, 1);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);

    private final Patient patient = Patient.builder().today(TODAY)
            .mrn("P-0001")
            .firstName("Invented")
            .lastName("Patient")
            .birthDate(BIRTH)
            .gender(Gender.FEMALE)
            .contact(ContactInfo.builder().email("invented@example.com").build())
            .build();

    @Test
    void aPatientCanBeDeactivatedAndReactivated() {
        patient.deactivate();
        assertThat(patient.getStatus()).isEqualTo(PatientStatus.INACTIVE);

        patient.reactivate();
        assertThat(patient.getStatus()).isEqualTo(PatientStatus.ACTIVE);
    }

    @Test
    void onlyAnInactivePatientCanBeReactivated() {
        assertThatThrownBy(patient::reactivate).isInstanceOf(StatusConflictException.class);
    }

    @Test
    void aDeceasedPatientStaysDeceased() {
        patient.recordDeath(LocalDate.of(2020, 5, 1), TODAY);

        assertThatThrownBy(patient::deactivate).isInstanceOf(StatusConflictException.class);
        assertThatThrownBy(patient::reactivate).isInstanceOf(StatusConflictException.class);
        assertThat(patient.getStatus()).isEqualTo(PatientStatus.DECEASED);
    }

    @Test
    void aDeathLiesBetweenTheBirthAndToday() {
        LocalDate beforeBirth = BIRTH.minusDays(1);
        LocalDate tomorrow = TODAY.plusDays(1);

        assertThatThrownBy(() -> patient.recordDeath(beforeBirth, TODAY)).isInstanceOf(ImpossibleValueException.class);
        assertThatThrownBy(() -> patient.recordDeath(tomorrow, TODAY)).isInstanceOf(ImpossibleValueException.class);
        assertThat(patient.getStatus()).isEqualTo(PatientStatus.ACTIVE);
    }

    @Test
    void aBirthDateCannotMoveAfterTheDeathOrIntoTheFuture() {
        patient.recordDeath(LocalDate.of(2020, 5, 1), TODAY);
        LocalDate afterDeath = LocalDate.of(2021, 1, 1);
        LocalDate tomorrow = TODAY.plusDays(1);

        assertThatThrownBy(() -> patient.updateDemographics("Invented", "Patient", afterDeath, Gender.FEMALE, TODAY))
                .isInstanceOf(ImpossibleValueException.class);
        assertThatThrownBy(() -> patient.updateDemographics("Invented", "Patient", tomorrow, Gender.FEMALE, TODAY))
                .isInstanceOf(ImpossibleValueException.class);
    }

    @Test
    void theAgeGrowsOnTheBirthdayAndStopsAtTheDeath() {
        assertThat(patient.ageOn(LocalDate.of(2025, 12, 31))).isEqualTo(35);
        assertThat(patient.ageOn(LocalDate.of(2026, 1, 1))).isEqualTo(36);

        patient.recordDeath(LocalDate.of(2020, 5, 1), TODAY);

        assertThat(patient.ageOn(TODAY)).isEqualTo(30);
    }
}
