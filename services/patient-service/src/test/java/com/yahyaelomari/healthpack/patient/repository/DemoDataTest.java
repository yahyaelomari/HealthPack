package com.yahyaelomari.healthpack.patient.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.patient.domain.Patient;
import com.yahyaelomari.healthpack.patient.domain.PatientStatus;
import com.yahyaelomari.healthpack.patient.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.jdbc.Sql;

/** The demo data still fits the tables and the entities. scripts/demo-data.sh loads the same file. */
@DataJpaTest
@Sql("file:../../infra/demo/patient.sql")
class DemoDataTest extends AbstractIntegrationTest {

    @Autowired
    private PatientRepository patients;

    @Test
    void thereArePatientsOfEveryStatus() {
        assertThat(patients.findAll()).extracting(Patient::getStatus).contains(PatientStatus.values());
    }
}
