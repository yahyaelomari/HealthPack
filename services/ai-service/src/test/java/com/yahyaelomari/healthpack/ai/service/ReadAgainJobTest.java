package com.yahyaelomari.healthpack.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.ai.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.ai.support.OtherServices;
import com.yahyaelomari.healthpack.ai.support.Stored;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.simple.JdbcClient;

/** What happens to the documents after a withdrawal has erased them. That the job runs by itself is in ListenersTest. */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class ReadAgainJobTest extends AbstractIntegrationTest {

    @Autowired
    private ReadAgainJob job;

    @Autowired
    private AssistantMemory memory;

    @Autowired
    private DocumentIndex index;

    @Autowired
    private JdbcClient jdbc;

    private Stored stored;

    @BeforeEach
    void nobodyWaits() {
        stored = new Stored(jdbc);
        jdbc.sql("DELETE FROM read_again").update();
    }

    /** The entry is there until the end, so whatever stops this service in the middle, the next run goes on. */
    @Test
    void whoeverAllowedItAgainHasTheirDocumentsAgain() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        index.read(patient, OtherServices.document(patient, "Potassium was normal."));
        memory.eraseAndReadAgain(patient);
        assertThat(stored.piecesOf(patient)).isEmpty();
        AtomicReference<List<UUID>> waitingMeanwhile = new AtomicReference<>();
        VOYAGE.whileItThinks(() -> waitingMeanwhile.set(waiting()));

        job.readAllDue();

        assertThat(stored.piecesOf(patient)).containsExactly("Potassium was normal.");
        assertThat(waitingMeanwhile.get()).containsExactly(patient);
        assertThat(waiting()).isEmpty();
    }

    @Test
    void whoeverDoesNotAllowItHasNothingReadAndIsDone() {
        UUID patient = OtherServices.patient();
        UUID document = OtherServices.document(patient, "Potassium was normal.");
        memory.eraseAndReadAgain(patient);

        job.readAllDue();

        assertThat(OtherServices.timesRead(document)).isZero();
        assertThat(VOYAGE.requests()).isEmpty();
        assertThat(waiting()).isEmpty();
    }

    @Test
    void whoeverCannotBeReadHoldsUpNobodyAndIsTriedAgainLater(CapturedOutput log) {
        UUID first = OtherServices.patientWhoAllowsIt();
        UUID second = OtherServices.patientWhoAllowsIt();
        OtherServices.document(first, "Potassium was normal.");
        OtherServices.document(second, "Sodium was normal.");
        memory.eraseAndReadAgain(first);
        memory.eraseAndReadAgain(second);
        VOYAGE.failsWith(401);

        job.readAllDue();

        assertThat(stored.piecesOf(first)).isEmpty();
        assertThat(stored.piecesOf(second)).containsExactly("Sodium was normal.");
        assertThat(waiting()).containsExactly(first);
        assertThat(dueAt(first))
                .isBetween(
                        OffsetDateTime.now().plusMinutes(9),
                        OffsetDateTime.now().plusMinutes(11));
        assertThat(log).contains(first.toString(), "Voyage answers 401");

        int requests = VOYAGE.requests().size();
        job.readAllDue();
        assertThat(VOYAGE.requests()).as("not in every run").hasSize(requests);

        letTimePass(Duration.ofMinutes(11));
        job.readAllDue();
        assertThat(stored.piecesOf(first)).containsExactly("Potassium was normal.");
        assertThat(waiting()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"identity", "patient", "document"})
    void whenAServiceIsDownThePatientStaysOnTheList(String service) {
        UUID patient = OtherServices.patientWhoAllowsIt();
        OtherServices.document(patient, "Potassium was normal.");
        memory.eraseAndReadAgain(patient);
        OtherServices.stop(service);

        job.readAllDue();

        assertThat(stored.piecesOf(patient)).isEmpty();
        assertThat(waiting()).containsExactly(patient);
    }

    /** The first document is read and erased again before the second one is there. Only the entry still knows of it. */
    @Test
    void anErasureWhileTheDocumentsAreReadIsNotForgotten() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        OtherServices.document(patient, "Potassium was normal.");
        OtherServices.document(patient, "Sodium was normal.");
        memory.eraseAndReadAgain(patient);
        VOYAGE.whileItThinks(() -> {
            if (VOYAGE.requests().size() == 2) {
                memory.eraseAndReadAgain(patient);
            }
        });

        job.readAllDue();

        assertThat(stored.piecesOf(patient)).containsExactly("Sodium was normal.");
        assertThat(waiting()).containsExactly(patient);

        job.readAllDue();

        assertThat(stored.piecesOf(patient)).containsExactlyInAnyOrder("Potassium was normal.", "Sodium was normal.");
        assertThat(waiting()).isEmpty();
    }

    /** The try that failed is about the erasure before. The new one doesn't have to wait for its ten minutes. */
    @Test
    void anErasureDuringATryThatFailsIsDueAtOnce() {
        UUID patient = OtherServices.patientWhoAllowsIt();
        OtherServices.document(patient, "Potassium was normal.");
        memory.eraseAndReadAgain(patient);
        VOYAGE.whileItThinks(() -> {
            if (VOYAGE.requests().size() == 1) {
                memory.eraseAndReadAgain(patient);
            }
        });
        VOYAGE.failsWith(401);
        job.readAllDue();
        assertThat(waiting()).containsExactly(patient);

        job.readAllDue();

        assertThat(stored.piecesOf(patient)).containsExactly("Potassium was normal.");
        assertThat(waiting()).isEmpty();
    }

    @Test
    void severalWithdrawalsOfOnePatientAreOneEntry() {
        UUID patient = OtherServices.patient();

        memory.eraseAndReadAgain(patient);
        memory.eraseAndReadAgain(patient);

        assertThat(waiting()).containsExactly(patient);
    }

    private List<UUID> waiting() {
        return jdbc.sql("SELECT patient_id FROM read_again").query(UUID.class).list();
    }

    private OffsetDateTime dueAt(UUID patient) {
        return jdbc.sql("SELECT due_at FROM read_again WHERE patient_id = ?")
                .param(patient)
                .query(OffsetDateTime.class)
                .single();
    }

    private void letTimePass(Duration time) {
        jdbc.sql("UPDATE read_again SET due_at = due_at - make_interval(secs => ?)")
                .param(time.toSeconds())
                .update();
    }
}
