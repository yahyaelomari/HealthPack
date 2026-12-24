package com.yahyaelomari.healthpack.pharmacy.repository;

import static com.yahyaelomari.healthpack.pharmacy.support.TestData.WARFARIN;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.prescription;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.pharmacy.domain.Dispense;
import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import com.yahyaelomari.healthpack.pharmacy.support.AbstractIntegrationTest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;

/** What the database refuses, even if the service had a bug. */
@DataJpaTest
class PrescriptionConstraintsTest extends AbstractIntegrationTest {

    private static final Instant NOW = Instant.parse("2099-01-11T16:00:00Z");

    private final UUID patient = UUID.randomUUID();

    @Autowired
    private PrescriptionRepository prescriptions;

    @Autowired
    private DispenseRepository dispenses;

    @Autowired
    private EntityManager entityManager;

    @Test
    void aPatientHasOneActivePrescriptionForADrug() {
        prescriptions.saveAndFlush(prescription(patient, WARFARIN, 0));
        Prescription same = prescription(patient, WARFARIN, 3);

        assertThatThrownBy(() -> prescriptions.saveAndFlush(same))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_prescription_active");
    }

    @Test
    void aNewOneIsPossibleWhenTheOldOneIsOverAndForAnotherPatient() {
        Prescription over = prescription(patient, WARFARIN, 0);
        over.dispense(NOW);
        prescriptions.saveAndFlush(over);
        Prescription next = prescription(patient, WARFARIN, 0);
        Prescription ofSomeoneElse = prescription(UUID.randomUUID(), WARFARIN, 0);

        assertThatCode(() -> prescriptions.saveAndFlush(next)).doesNotThrowAnyException();
        assertThatCode(() -> prescriptions.saveAndFlush(ofSomeoneElse)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 366})
    void aSupplyLastsFromOneDayToAYear(int days) {
        Prescription impossible = prescription(patient, WARFARIN, 0, days);

        assertThatThrownBy(() -> prescriptions.saveAndFlush(impossible))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("prescription_days_supply_check");
    }

    /** Otherwise a drug that was handed out for the last time could be overlooked when the next one is checked. */
    @Test
    void whatWasHandedOutHasAnEndAndNothingElseHas() {
        prescriptions.saveAndFlush(prescription(patient, WARFARIN, 0));
        Query endWithoutBeginning = entityManager.createNativeQuery("UPDATE prescription SET supply_until = now()");
        Query beginningWithoutEnd =
                entityManager.createNativeQuery("UPDATE prescription SET times_dispensed = 1, status = 'COMPLETED'");

        entityManager.createNativeQuery("SAVEPOINT untouched").executeUpdate();
        assertThatThrownBy(endWithoutBeginning::executeUpdate).hasStackTraceContaining("chk_prescription_supply");
        entityManager.createNativeQuery("ROLLBACK TO untouched").executeUpdate();
        assertThatThrownBy(beginningWithoutEnd::executeUpdate).hasStackTraceContaining("chk_prescription_supply");
    }

    @Test
    void theSameRefillIsNotHandedOutTwice() {
        UUID id = prescriptions.saveAndFlush(prescription(patient, WARFARIN, 3)).getId();
        dispenses.saveAndFlush(dispense(id, 1, UUID.randomUUID()));
        Dispense sameNumber = dispense(id, 1, UUID.randomUUID());

        assertThatThrownBy(() -> dispenses.saveAndFlush(sameNumber))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_dispense_number");
    }

    @Test
    void theSameRequestDoesNotHandOutTwice() {
        UUID key = UUID.randomUUID();
        UUID id = prescriptions.saveAndFlush(prescription(patient, WARFARIN, 3)).getId();
        dispenses.saveAndFlush(dispense(id, 1, key));
        Dispense sameKey = dispense(id, 2, key);

        assertThatThrownBy(() -> dispenses.saveAndFlush(sameKey))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_dispense_idempotency_key");
    }

    private static Dispense dispense(UUID prescriptionId, int number, UUID key) {
        return Dispense.builder()
                .prescriptionId(prescriptionId)
                .number(number)
                .quantity(30)
                .idempotencyKey(key)
                .dispensedAt(NOW)
                .build();
    }
}
