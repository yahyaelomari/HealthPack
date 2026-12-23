package com.yahyaelomari.healthpack.clinical.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.clinical.domain.Encounter;
import com.yahyaelomari.healthpack.clinical.domain.EncounterStatus;
import com.yahyaelomari.healthpack.clinical.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.jdbc.Sql;

/** The demo data still fits the tables and the entities. scripts/demo-data.sh loads the same file. */
@DataJpaTest
@Sql("file:../../infra/demo/clinical.sql")
class DemoDataTest extends AbstractIntegrationTest {

    @Autowired
    private EncounterRepository encounters;

    @Autowired
    private ObservationRepository observations;

    @Autowired
    private ConditionRepository conditions;

    @Test
    void thereAreFinishedVisitsWithMeasurementsAndDiagnoses() {
        assertThat(encounters.findAll()).extracting(Encounter::getStatus).contains(EncounterStatus.FINISHED);
        assertThat(observations.findAll()).isNotEmpty();
        assertThat(conditions.findAll()).isNotEmpty();
    }
}
