package com.yahyaelomari.healthpack.ai.repository;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The patients whose documents have to be read once more, one row for each. All times are the database's, because the
 * clocks of two copies of this service can differ.
 */
@Repository
@RequiredArgsConstructor
public class ReadAgainList {

    /** @param mark of the last erasure. When there is another one in the meantime, this entry is out of date */
    public record Entry(UUID patientId, UUID mark) {}

    private final JdbcClient jdbc;

    /** Call it in the transaction that erases, so that no stop of this service can come between the two. */
    public void add(UUID patientId) {
        jdbc.sql("""
                        INSERT INTO read_again (patient_id, mark, due_at) VALUES (:patient, gen_random_uuid(), now())
                        ON CONFLICT (patient_id) DO UPDATE SET mark = excluded.mark, due_at = excluded.due_at""").param("patient", patientId).update();
    }

    /** Whoever has waited longest first. */
    public List<Entry> due(int most) {
        return jdbc.sql("""
                        SELECT patient_id, mark FROM read_again WHERE due_at <= now()
                        ORDER BY due_at, patient_id LIMIT :most""").param("most", most).query(Entry.class).list();
    }

    /** The documents are read. If something was erased since, the entry stays, because then some may be missing. */
    public void remove(Entry read) {
        jdbc.sql("DELETE FROM read_again WHERE patient_id = :patient AND mark = :mark")
                .param("patient", read.patientId())
                .param("mark", read.mark())
                .update();
    }

    /** It didn't work. If something was erased since, the entry stays due. */
    public void putOff(Entry failed, Duration wait) {
        jdbc.sql("""
                        UPDATE read_again SET due_at = now() + make_interval(secs => :seconds)
                        WHERE patient_id = :patient AND mark = :mark""")
                .param("seconds", wait.toSeconds())
                .param("patient", failed.patientId())
                .param("mark", failed.mark())
                .update();
    }
}
