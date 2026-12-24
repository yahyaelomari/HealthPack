package com.yahyaelomari.healthpack.ai.repository;

import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** How many questions a patient has asked today. */
@Repository
@RequiredArgsConstructor
public class DailyLimit {

    private final JdbcClient jdbc;
    private final PatientLock lock;

    /**
     * Counts a question, once however often it is tried.
     *
     * @return false when the patient has asked enough for this day, and the question is a new one
     */
    @Transactional
    public boolean allows(UUID questionId, UUID patientId, LocalDate day, int most) {
        // Otherwise two questions at the same moment would both be the last one
        lock.hold(patientId);
        if (isCounted(questionId, patientId)) {
            return true;
        }
        if (countOf(patientId, day) >= most) {
            return false;
        }
        jdbc.sql("INSERT INTO asked_question (id, patient_id, asked_on) VALUES (:id, :patient, :day)")
                .param("id", questionId)
                .param("patient", patientId)
                .param("day", day)
                .update();
        return true;
    }

    /** Only the count of today matters. */
    public void deleteBefore(LocalDate day) {
        jdbc.sql("DELETE FROM asked_question WHERE asked_on < :day")
                .param("day", day)
                .update();
    }

    private boolean isCounted(UUID questionId, UUID patientId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM asked_question WHERE id = :id AND patient_id = :patient)")
                .param("id", questionId)
                .param("patient", patientId)
                .query(Boolean.class)
                .single();
    }

    private int countOf(UUID patientId, LocalDate day) {
        return jdbc.sql("SELECT count(*) FROM asked_question WHERE patient_id = :patient AND asked_on = :day")
                .param("patient", patientId)
                .param("day", day)
                .query(Integer.class)
                .single();
    }
}
