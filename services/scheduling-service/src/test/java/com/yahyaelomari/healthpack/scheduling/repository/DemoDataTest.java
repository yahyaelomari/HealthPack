package com.yahyaelomari.healthpack.scheduling.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.AppointmentStatus;
import com.yahyaelomari.healthpack.scheduling.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.jdbc.Sql;

/** The demo data still fits the tables and the entities. scripts/demo-data.sh loads the same file. */
@DataJpaTest
@Sql("file:../../infra/demo/scheduling.sql")
class DemoDataTest extends AbstractIntegrationTest {

    @Autowired
    private AppointmentRepository appointments;

    @Autowired
    private AvailabilityRuleRepository workingHours;

    @Test
    void thereAreAppointmentsOfEveryStatusAndHoursToBookIn() {
        assertThat(appointments.findAll()).extracting(Appointment::getStatus).contains(AppointmentStatus.values());
        assertThat(workingHours.findAll()).isNotEmpty();
    }
}
