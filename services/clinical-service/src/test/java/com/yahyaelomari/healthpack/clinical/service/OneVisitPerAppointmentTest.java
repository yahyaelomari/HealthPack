package com.yahyaelomari.healthpack.clinical.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.clinical.api.dto.EncounterResponse;
import com.yahyaelomari.healthpack.clinical.api.dto.OpenEncounterRequest;
import com.yahyaelomari.healthpack.clinical.domain.EncounterType;
import com.yahyaelomari.healthpack.clinical.grpc.PatientClient;
import com.yahyaelomari.healthpack.clinical.grpc.PatientState;
import com.yahyaelomari.healthpack.clinical.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Against the real database, because the rule is an index there. */
@SpringBootTest
class OneVisitPerAppointmentTest extends AbstractIntegrationTest {

    private final UUID patientId = UUID.randomUUID();
    private final UUID appointmentId = UUID.randomUUID();

    @Autowired
    private EncounterService encounters;

    @Autowired
    private JdbcClient database;

    @MockitoBean
    private PatientClient patients;

    @BeforeEach
    void thePatientIsKnown() {
        when(patients.stateOf(any())).thenReturn(PatientState.ACTIVE);
    }

    @Test
    void ofTwoStartsAtTheSameMomentOneWins() throws Exception {
        int clicks = 4;
        CyclicBarrier together = new CyclicBarrier(clicks);
        List<EncounterResponse> started = new ArrayList<>();
        List<Throwable> refused = new ArrayList<>();
        try (var threads = Executors.newFixedThreadPool(clicks)) {
            List<Future<EncounterResponse>> all = new ArrayList<>();
            for (int i = 0; i < clicks; i++) {
                all.add(threads.submit(() -> {
                    together.await();
                    return start(appointmentId);
                }));
            }
            for (Future<EncounterResponse> one : all) {
                try {
                    started.add(one.get());
                } catch (ExecutionException e) {
                    refused.add(e.getCause());
                }
            }
        }

        assertThat(started).hasSize(1);
        assertThat(refused)
                .hasSize(clicks - 1)
                .allSatisfy(problem -> assertThat(problem)
                        .isInstanceOf(StatusConflictException.class)
                        .hasMessage("Appointment " + appointmentId + " already has a visit"));
        // The others left no trace, so nobody hears of a visit that isn't there
        assertThat(facts()).isEqualTo(1);
        assertThat(visits()).isEqualTo(1);
    }

    @Test
    void aCancelledVisitMayBeStartedAgain() {
        encounters.cancel(start(appointmentId).id(), "Started for the wrong patient");

        assertThat(start(appointmentId).appointmentId()).isEqualTo(appointmentId);
        assertThatThrownBy(() -> start(appointmentId)).isInstanceOf(StatusConflictException.class);
    }

    @Test
    void visitsWithoutAnAppointmentAreNotLimited() {
        start(null);
        start(null);

        assertThat(visits()).isEqualTo(2);
    }

    private EncounterResponse start(UUID appointment) {
        return encounters.open(new OpenEncounterRequest(
                patientId,
                UUID.randomUUID(),
                appointment,
                EncounterType.AMBULATORY,
                Instant.parse("2026-01-11T14:00:00Z"),
                "check-up"));
    }

    private long visits() {
        return encounters.findByPatientId(patientId, Pageable.ofSize(10)).getTotalElements();
    }

    private long facts() {
        return database.sql("select count(*) from outbox_event where event -> 'data' ->> 'patientId' = ?")
                .param(patientId.toString())
                .query(Long.class)
                .single();
    }
}
