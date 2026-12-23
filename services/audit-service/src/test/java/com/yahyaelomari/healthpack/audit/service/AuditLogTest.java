package com.yahyaelomari.healthpack.audit.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.audit.domain.AuditEntry;
import com.yahyaelomari.healthpack.audit.domain.ChainHash;
import com.yahyaelomari.healthpack.audit.domain.Fact;
import com.yahyaelomari.healthpack.audit.repository.AuditEntryRepository;
import com.yahyaelomari.healthpack.audit.support.AbstractIntegrationTest;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Entries stay in the database after a test, as they do in life: each test looks only at what it added. */
@SpringBootTest
class AuditLogTest extends AbstractIntegrationTest {

    @Autowired
    private AuditLog auditLog;

    @Autowired
    private AuditEntryRepository entries;

    @Autowired
    private ChainHash chain;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void anEntryHoldsTheFactAsItWasReadAndFollowsTheOneBeforeIt() {
        Fact first = fact();
        Fact second = fact();

        auditLog.append(first);
        auditLog.append(second);

        AuditEntry one = entryOf(first);
        AuditEntry two = entryOf(second);
        assertThat(two.getPosition()).isEqualTo(one.getPosition() + 1);
        assertThat(two.getPreviousHash()).isEqualTo(one.getHash());
        assertThat(two.getHash())
                .isEqualTo(chain.next(one.getHash(), two.getPosition(), two.getRecordedAt(), second.text()));
        assertThat(two.getEvent()).isEqualTo(second.text());
        assertThat(two.getType()).isEqualTo("appointment.booked");
        assertThat(two.getActor()).isEqualTo("login-7");
        assertThat(two.getPatientId()).isEqualTo(second.patientId());
    }

    @Test
    void aFactThatArrivesTwiceIsRecordedOnce() {
        Fact fact = fact();

        assertThat(auditLog.append(fact)).isTrue();
        assertThat(auditLog.append(fact)).isFalse();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_entry WHERE event_id = ?", Integer.class, fact.id()))
                .isOne();
    }

    @Test
    void severalCopiesOfTheServiceBuildOneChain() {
        List<Fact> facts = IntStream.range(0, 100).mapToObj(number -> fact()).toList();

        // Every fact twice, and all at the same time
        CompletableFuture.allOf(IntStream.range(0, 200)
                        .mapToObj(number -> CompletableFuture.runAsync(() -> auditLog.append(facts.get(number % 100))))
                        .toArray(CompletableFuture[]::new))
                .join();

        List<AuditEntry> all = entries.findAll(Sort.by("position"));
        assertThat(all)
                .extracting(AuditEntry::getEventId)
                .containsAll(facts.stream().map(Fact::id).toList());
        String previous = "0".repeat(64);
        long position = 0;
        for (AuditEntry entry : all) {
            position++;
            assertThat(entry.getPosition()).isEqualTo(position);
            assertThat(entry.getPreviousHash()).isEqualTo(previous);
            previous = entry.getHash();
        }
        assertThat(jdbc.queryForObject("SELECT hash FROM audit_head", String.class))
                .isEqualTo(previous);
    }

    @Test
    void theDatabaseRefusesToChangeTheLog() {
        auditLog.append(fact());

        assertThatThrownBy(() -> jdbc.update("UPDATE audit_entry SET actor = 'someone else'"))
                .hasMessageContaining("can only be added to");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_entry")).hasMessageContaining("can only be added to");
        assertThatThrownBy(() -> jdbc.execute("TRUNCATE audit_entry")).hasMessageContaining("can only be added to");
    }

    private AuditEntry entryOf(Fact fact) {
        Long position =
                jdbc.queryForObject("SELECT position FROM audit_entry WHERE event_id = ?", Long.class, fact.id());
        return entries.findById(position).orElseThrow();
    }

    private static Fact fact() {
        return Fact.read(JsonMapper.shared(), """
                {"specversion": "1.0", "id": "%s", "source": "scheduling-service", "type": "appointment.booked",
                 "subject": "%s", "time": "2099-01-05T09:00:00.123456Z", "actor": "login-7",
                 "data": {"patientId": "%s"}}""".formatted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()));
    }
}
