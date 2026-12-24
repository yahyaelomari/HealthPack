package com.yahyaelomari.healthpack.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ConsentTest {

    private static final Instant GRANTED = Instant.parse("2026-01-10T10:00:00Z");
    private static final Instant LATER = GRANTED.plusSeconds(60);

    @Test
    void itIsOpenUntilItIsWithdrawn() {
        Consent consent = consentWithId(UUID.randomUUID());
        assertThat(consent.isOpen()).isTrue();

        consent.withdraw(LATER);

        assertThat(consent.isOpen()).isFalse();
        assertThat(consent.getWithdrawnAt()).isEqualTo(LATER);
    }

    @Test
    void whenItEndedIsNeverRewritten() {
        Consent consent = consentWithId(UUID.randomUUID());
        consent.withdraw(LATER);
        Instant evenLater = LATER.plusSeconds(60);

        assertThatThrownBy(() -> consent.withdraw(evenLater)).isInstanceOf(StatusConflictException.class);
        assertThat(consent.getWithdrawnAt()).isEqualTo(LATER);
    }

    @Test
    void aClockThatIsBehindStopsNobodyFromWithdrawing() {
        Consent consent = consentWithId(UUID.randomUUID());

        consent.withdraw(GRANTED.minusMillis(5));

        assertThat(consent.getWithdrawnAt()).isEqualTo(GRANTED);
    }

    @Test
    void twoConsentsAreTheSameOnlyWhenTheyAreTheSameRow() {
        UUID id = UUID.randomUUID();

        assertThat(consentWithId(id))
                .isEqualTo(consentWithId(id))
                .hasSameHashCodeAs(consentWithId(id))
                .isNotEqualTo(consentWithId(UUID.randomUUID()));
        assertThat(consentWithId(null)).as("not saved yet").isNotEqualTo(consentWithId(null));
    }

    @Test
    void whoseConsentItIsStaysOutOfTheLogs() {
        Consent consent = consentWithId(UUID.randomUUID());

        assertThat(consent)
                .asString()
                .contains("AI_ASSISTANT", "open=true")
                .doesNotContain(consent.getPatientId().toString());
    }

    private static Consent consentWithId(UUID id) {
        Consent consent = new Consent();
        ReflectionTestUtils.setField(consent, "id", id);
        ReflectionTestUtils.setField(consent, "patientId", UUID.randomUUID());
        ReflectionTestUtils.setField(consent, "scope", ConsentScope.AI_ASSISTANT);
        ReflectionTestUtils.setField(consent, "grantedAt", GRANTED);
        return consent;
    }
}
