package com.yahyaelomari.healthpack.pharmacy.domain;

import static com.yahyaelomari.healthpack.pharmacy.support.TestData.WARFARIN;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.prescription;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** How often a prescription can be handed out. */
class PrescriptionTest {

    private static final Instant NOW = Instant.parse("2099-01-11T16:00:00Z");

    private final Prescription twoRefills = prescription(UUID.randomUUID(), WARFARIN, 2);

    @Test
    void theFirstTimeUsesNoRefill() {
        assertThat(twoRefills.getRefillsLeft()).isEqualTo(2);

        assertThat(twoRefills.dispense(NOW)).isEqualTo(1);

        assertThat(twoRefills.getRefillsLeft()).isEqualTo(2);
        assertThat(twoRefills.getStatus()).isEqualTo(PrescriptionStatus.ACTIVE);
    }

    @Test
    void theLastRefillCompletesIt() {
        twoRefills.dispense(NOW);

        assertThat(twoRefills.dispense(NOW)).isEqualTo(2);
        assertThat(twoRefills.getRefillsLeft()).isEqualTo(1);
        assertThat(twoRefills.getStatus()).isEqualTo(PrescriptionStatus.ACTIVE);

        assertThat(twoRefills.dispense(NOW)).isEqualTo(3);
        assertThat(twoRefills.getRefillsLeft()).isZero();
        assertThat(twoRefills.getStatus()).isEqualTo(PrescriptionStatus.COMPLETED);
        assertThatThrownBy(() -> twoRefills.dispense(NOW))
                .isInstanceOf(StatusConflictException.class)
                .hasMessageContaining("is COMPLETED and can't be handed out");
        assertThat(twoRefills.getTimesDispensed()).isEqualTo(3);
    }

    @Test
    void withoutRefillsTheFirstTimeIsTheLast() {
        Prescription once = prescription(UUID.randomUUID(), WARFARIN, 0);

        once.dispense(NOW);

        assertThat(once.getStatus()).isEqualTo(PrescriptionStatus.COMPLETED);
        assertThatThrownBy(() -> once.cancel("too late")).isInstanceOf(StatusConflictException.class);
    }

    @Test
    void aCancelledPrescriptionHasNoRefillsLeft() {
        twoRefills.dispense(NOW);

        twoRefills.cancel("a rash");

        assertThat(twoRefills.getRefillsLeft()).isZero();
        assertThat(twoRefills.getTimesDispensed()).isEqualTo(1);
        assertThatThrownBy(() -> twoRefills.dispense(NOW))
                .isInstanceOf(StatusConflictException.class)
                .hasMessageContaining("is CANCELLED");
    }

    @Test
    void theFirstSupplyStartsWhenItIsHandedOut() {
        Prescription tenDays = prescription(UUID.randomUUID(), WARFARIN, 1, 10);
        assertThat(tenDays.getSupplyUntil()).isNull();

        tenDays.dispense(NOW);

        assertThat(tenDays.getSupplyUntil()).isEqualTo("2099-01-21T16:00:00Z");
    }

    @ParameterizedTest(name = "fetched {0}, lasts until {1}")
    @CsvSource({
        // Early: what is left is used up first
        "2099-01-11T16:00:00Z, 2099-01-31T16:00:00Z",
        "2099-01-16T16:00:00Z, 2099-01-31T16:00:00Z",
        // Just in time
        "2099-01-21T16:00:00Z, 2099-01-31T16:00:00Z",
        // After it ran out: the days without the drug don't count
        "2099-01-21T16:00:01Z, 2099-01-31T16:00:01Z",
        "2099-03-01T09:00:00Z, 2099-03-11T09:00:00Z"
    })
    void aRefillStartsWhenTheLastSupplyEndsButNotInThePast(Instant fetched, Instant end) {
        Prescription tenDays = prescription(UUID.randomUUID(), WARFARIN, 1, 10);
        tenDays.dispense(NOW); // until 2099-01-21T16:00:00Z

        tenDays.dispense(fetched);

        assertThat(tenDays.getSupplyUntil()).isEqualTo(end);
    }

    @Test
    void whatIsLoggedSaysNothingAboutTheDrug() {
        assertThat(twoRefills.toString()).doesNotContain("warfarin", "855332", "tablet");
    }
}
