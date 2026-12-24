package com.yahyaelomari.healthpack.identity.service;

import static com.yahyaelomari.healthpack.identity.domain.ConsentScope.AI_ASSISTANT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.yahyaelomari.healthpack.identity.event.ConsentFacts;
import com.yahyaelomari.healthpack.identity.support.AbstractIntegrationTest;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionOperations;

/** Two changes at the same moment, and a change whose fact can't be saved. The rest is in ConsentApiTest. */
@SpringBootTest
class ConsentServiceTest extends AbstractIntegrationTest {

    private final UUID patient = UUID.randomUUID();

    @Autowired
    private ConsentService consents;

    @Autowired
    private TransactionOperations transaction;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private JdbcClient jdbc;

    @MockitoSpyBean
    private ConsentFacts facts;

    @AfterEach
    void leaveNothingBehind() {
        jdbc.sql("DELETE FROM consent").update();
        jdbc.sql("DELETE FROM outbox_event").update();
    }

    @Test
    void allowingItTwiceAtTheSameMomentIsOneConsentAndOneFact() throws Exception {
        atTheSameMoment(() -> consents.grant(patient, AI_ASSISTANT), () -> consents.grant(patient, AI_ASSISTANT));

        assertThat(consents.isGranted(patient, AI_ASSISTANT)).isTrue();
        assertThat(rows()).isEqualTo(1);
        assertThat(factTypes()).containsExactly("consent.granted");
    }

    @Test
    void takingItBackTwiceAtTheSameMomentIsOneFact() throws Exception {
        consents.grant(patient, AI_ASSISTANT);

        atTheSameMoment(() -> consents.withdraw(patient, AI_ASSISTANT), () -> consents.withdraw(patient, AI_ASSISTANT));

        assertThat(consents.isGranted(patient, AI_ASSISTANT)).isFalse();
        assertThat(rows()).isEqualTo(1);
        assertThat(factTypes()).containsExactly("consent.granted", "consent.withdrawn");
    }

    /** The insert must not take the row that is about to end for an open one, or the patient's yes would be lost. */
    @Test
    void allowingItWhileAWithdrawalIsBeingSavedMakesANewConsent() throws Exception {
        consents.grant(patient, AI_ASSISTANT);

        atTheSameMoment(
                () -> {
                    consents.withdraw(patient, AI_ASSISTANT);
                    entityManager.flush(); // written, but not committed yet
                },
                () -> consents.grant(patient, AI_ASSISTANT));

        assertThat(consents.isGranted(patient, AI_ASSISTANT)).isTrue();
        assertThat(rows()).isEqualTo(2);
        assertThat(factTypes()).containsExactly("consent.granted", "consent.withdrawn", "consent.granted");
    }

    @Test
    void itIsNotAllowedWhenTheFactCannotBeSaved() {
        doThrow(new IllegalStateException("no room")).when(facts).granted(any());

        assertThatThrownBy(() -> consents.grant(patient, AI_ASSISTANT)).isInstanceOf(IllegalStateException.class);

        assertThat(rows()).isZero();
    }

    @Test
    void itIsNotTakenBackWhenTheFactCannotBeSaved() {
        consents.grant(patient, AI_ASSISTANT);
        doThrow(new IllegalStateException("no room")).when(facts).withdrawn(any());

        assertThatThrownBy(() -> consents.withdraw(patient, AI_ASSISTANT)).isInstanceOf(IllegalStateException.class);

        assertThat(consents.isGranted(patient, AI_ASSISTANT)).isTrue();
    }

    /** The second starts while the first is not saved yet, and really waits for it. */
    private void atTheSameMoment(Runnable first, Runnable second) throws Exception {
        try (ExecutorService other = Executors.newSingleThreadExecutor()) {
            Future<?> waiting = transaction.execute(status -> {
                first.run();
                Future<?> started = other.submit(second);
                await().atMost(Duration.ofSeconds(10)).until(this::someoneWaits);
                return started;
            });
            waiting.get(10, TimeUnit.SECONDS);
        }
    }

    private boolean someoneWaits() {
        return jdbc.sql("SELECT EXISTS (SELECT FROM pg_locks WHERE NOT granted)")
                .query(Boolean.class)
                .single();
    }

    private int rows() {
        return jdbc.sql("SELECT count(*) FROM consent WHERE patient_id = :patient")
                .param("patient", patient)
                .query(Integer.class)
                .single();
    }

    private List<String> factTypes() {
        return jdbc.sql("SELECT event ->> 'type' FROM outbox_event ORDER BY position")
                .query(String.class)
                .list();
    }
}
