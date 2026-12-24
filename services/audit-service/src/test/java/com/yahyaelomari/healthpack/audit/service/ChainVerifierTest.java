package com.yahyaelomari.healthpack.audit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.audit.domain.AuditEntry;
import com.yahyaelomari.healthpack.audit.domain.ChainHash;
import com.yahyaelomari.healthpack.audit.domain.ChainVerification;
import com.yahyaelomari.healthpack.audit.exception.NeverVerifiedException;
import com.yahyaelomari.healthpack.audit.repository.AuditEntryRepository;
import com.yahyaelomari.healthpack.audit.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.audit.support.Facts;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.persistence.EntityManager;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Someone with full access to the database changes the log. Each test is rolled back, so the log stays whole. */
@SpringBootTest
@Transactional
class ChainVerifierTest extends AbstractIntegrationTest {

    @Autowired
    private ChainVerifier verifier;

    @Autowired
    private AuditLog auditLog;

    @Autowired
    private AuditEntryRepository entries;

    @Autowired
    private ChainHash chain;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private MeterRegistry meters;

    private long end;

    @BeforeEach
    void fiveMoreEntries() {
        IntStream.range(0, 5).forEach(number -> auditLog.append(Facts.about(UUID.randomUUID(), "login-7")));
        entityManager.flush();
        end = jdbc.queryForObject("SELECT position FROM audit_head", Long.class);
    }

    @Test
    void aLogThatNobodyTouchedIsIntact() {
        ChainVerification found = verifier.verify();

        assertThat(found.isIntact()).isTrue();
        assertThat(found.getEntries()).isEqualTo(end);
        assertThat(found.getLastHash()).isEqualTo(hashAt(end));
        assertThat(verifier.last().getId()).isEqualTo(found.getId());
    }

    @Test
    void aLogOfSeveralBatchesIsIntact() {
        IntStream.range(0, 1001).forEach(number -> auditLog.append(Facts.about(UUID.randomUUID(), null)));
        entityManager.flush();
        entityManager.clear();

        ChainVerification found = verifier.verify();

        assertThat(found.isIntact()).isTrue();
        assertThat(found.getEntries()).isEqualTo(end + 1001);
    }

    @Test
    void aChangedFactIsFound() {
        tamper("UPDATE audit_entry SET event = replace(event, 'login-7', 'login-8') WHERE position = ?", end - 2);

        assertBroken(end - 2, "changed");
    }

    @Test
    void aFactThatCanNotBeReadAnyMoreIsFound() {
        tamper("UPDATE audit_entry SET event = '' WHERE position = ?", end - 2);

        assertBroken(end - 2, "changed");
    }

    @Test
    void aChangeOfOnlyTheSearchableColumnsIsFound() {
        tamper("UPDATE audit_entry SET actor = 'login-8' WHERE position = ?", end - 2);

        assertBroken(end - 2, "changed");
    }

    @Test
    void aRemovedEntryIsFound() {
        tamper("DELETE FROM audit_entry WHERE position = ?", end - 2);

        assertBroken(end - 2, "missing");
    }

    @Test
    void aRemovedEndIsFound() {
        tamper("DELETE FROM audit_entry WHERE position > ?", end - 2);

        assertBroken(end - 1, "missing");
    }

    @Test
    void aRemovedEndIsFoundEvenWhenTheNotedEndFits() {
        verifier.verify();
        tamper("DELETE FROM audit_entry WHERE position > ?", end - 2);
        tamper(
                "UPDATE audit_head SET position = ?, hash = (SELECT hash FROM audit_entry e WHERE e.position = ?)",
                end - 2,
                end - 2);

        assertBroken(end - 1, "missing, but it was here at an earlier check");
    }

    @Test
    void aChangedNoteOfTheEndIsFound() {
        tamper("UPDATE audit_head SET hash = repeat('0', 64) WHERE position = ?", end);

        assertBroken(end + 1, "missing, or the noted end of the log was changed");
    }

    @Test
    void aLogThatWasWrittenAgainWithTheRightKeyIsFound() {
        verifier.verify();
        AuditEntry last = entries.findById(end).orElseThrow();
        String event = last.getEvent().replace("login-7", "login-8");
        String hash = chain.next(last.getPreviousHash(), end, last.getRecordedAt(), event);
        tamper("UPDATE audit_entry SET event = ?, actor = 'login-8', hash = ? WHERE position = ?", event, hash, end);
        tamper("UPDATE audit_head SET hash = ?", hash);

        assertBroken(end, "another one than at an earlier check");
    }

    @Test
    void theNightlyCheckIsKept() {
        verifier.verifyEveryNight();

        assertThat(verifier.last().getEntries()).isEqualTo(end);
    }

    @Test
    void beforeTheFirstCheckThereIsNoResult() {
        jdbc.update("DELETE FROM chain_verification");

        assertThatThrownBy(() -> verifier.last()).isInstanceOf(NeverVerifiedException.class);
    }

    @Test
    void whatTheLastCheckFoundIsReported() {
        Gauge broken = meters.get("healthpack.audit.broken").gauge();
        jdbc.update("DELETE FROM chain_verification");
        assertThat(broken.value()).isNaN();

        verifier.verify();
        assertThat(broken.value()).isZero();

        tamper("DELETE FROM audit_entry WHERE position = ?", end - 2);
        verifier.verify();
        assertThat(broken.value()).isEqualTo(1);
    }

    private void assertBroken(long position, String problem) {
        ChainVerification found = verifier.verify();

        assertThat(found.isIntact()).isFalse();
        assertThat(found.getBrokenAt()).isEqualTo(position);
        assertThat(found.getProblem()).isEqualTo(problem);
        assertThat(found.getEntries()).isEqualTo(position - 1);
    }

    private void tamper(String sql, Object... values) {
        entityManager.flush();
        jdbc.execute("SET LOCAL session_replication_role = replica"); // turns the triggers off
        assertThat(jdbc.update(sql, values)).isPositive();
        entityManager.clear();
    }

    private String hashAt(long position) {
        return jdbc.queryForObject("SELECT hash FROM audit_entry WHERE position = ?", String.class, position);
    }
}
