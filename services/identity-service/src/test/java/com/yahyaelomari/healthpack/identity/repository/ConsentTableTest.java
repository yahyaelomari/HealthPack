package com.yahyaelomari.healthpack.identity.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.identity.support.AbstractIntegrationTest;
import java.sql.Types;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** What the table itself refuses, whatever the code above it does. */
@DataJpaTest
class ConsentTableTest extends AbstractIntegrationTest {

    private static final OffsetDateTime MONDAY = OffsetDateTime.parse("2026-01-05T10:00:00Z");
    private static final OffsetDateTime TUESDAY = MONDAY.plusDays(1);

    private final UUID patient = UUID.randomUUID();

    @Autowired
    private JdbcClient jdbc;

    @Test
    void aPatientHasAtMostOneOpenConsentForAScope() {
        insert(patient, "AI_ASSISTANT", MONDAY, null);

        assertThatThrownBy(() -> insert(patient, "AI_ASSISTANT", TUESDAY, null))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uq_consent_open");
    }

    @Test
    void withdrawnOnesAndOtherPatientsDoNotCount() {
        insert(patient, "AI_ASSISTANT", MONDAY, MONDAY);
        insert(patient, "AI_ASSISTANT", MONDAY, TUESDAY);
        insert(patient, "AI_ASSISTANT", TUESDAY, null);
        insert(UUID.randomUUID(), "AI_ASSISTANT", TUESDAY, null);

        assertThat(jdbc.sql("SELECT count(*) FROM consent WHERE patient_id = :patient")
                        .param("patient", patient)
                        .query(Integer.class)
                        .single())
                .isEqualTo(3);
    }

    @Test
    void nothingEndsBeforeItBegan() {
        assertThatThrownBy(() -> insert(patient, "AI_ASSISTANT", TUESDAY, MONDAY))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("chk_consent_period");
    }

    @Test
    void anUnknownScopeIsRefused() {
        assertThatThrownBy(() -> insert(patient, "EVERYTHING", MONDAY, null))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private void insert(UUID patientId, String scope, OffsetDateTime grantedAt, OffsetDateTime withdrawnAt) {
        jdbc.sql("""
                        INSERT INTO consent (id, patient_id, scope, granted_at, withdrawn_at, version)
                        VALUES (gen_random_uuid(), :patient, :scope, :granted, :withdrawn, 0)""")
                .param("patient", patientId)
                .param("scope", scope)
                .param("granted", grantedAt)
                .param("withdrawn", withdrawnAt, Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
    }
}
