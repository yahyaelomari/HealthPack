package com.yahyaelomari.healthpack.ai.repository;

import com.yahyaelomari.healthpack.ai.domain.Answer;
import com.yahyaelomari.healthpack.ai.domain.Question;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes down questions and their answers. The row of a question is there before its answer. When the patient takes back
 * the consent in between, the row is deleted, and then there is nothing left that the answer could be saved to.
 */
@Repository
@RequiredArgsConstructor
public class QuestionLog {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    /** Without any text yet. Another try of the same question uses the row that is there. */
    public void begin(Question question, Instant now) {
        jdbc.sql("""
                        INSERT INTO rag_query (id, patient_id, asked_at) VALUES (:id, :patient, :now)
                        ON CONFLICT (id) DO NOTHING""")
                .param("id", question.id())
                .param("patient", question.patientId())
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    /**
     * @param text the question without identifiers
     * @return false when the row is gone, because everything about the patient was erased in the meantime
     */
    public boolean finish(Question question, String text, Answer answer, Instant now) {
        return jdbc.sql("""
                        UPDATE rag_query
                        SET question = :question, answer = :answer, citations = CAST(:citations AS jsonb), model = :model,
                            input_tokens = :input, cache_read_tokens = :cacheRead, output_tokens = :output,
                            answered_at = :now
                        WHERE id = :id AND patient_id = :patient""")
                        .param("question", text)
                        .param("answer", answer.text())
                        .param("citations", json.writeValueAsString(answer.citations()))
                        .param("model", answer.model())
                        .param("input", answer.inputTokens())
                        .param("cacheRead", answer.cacheReadTokens())
                        .param("output", answer.outputTokens())
                        .param("now", now.atOffset(ZoneOffset.UTC))
                        .param("id", question.id())
                        .param("patient", question.patientId())
                        .update()
                == 1;
    }

    /** There is no answer. If an earlier try had one, it stays. */
    public void forget(Question question) {
        jdbc.sql("DELETE FROM rag_query WHERE id = :id AND patient_id = :patient AND answer IS NULL")
                .param("id", question.id())
                .param("patient", question.patientId())
                .update();
    }

    public void deleteAllOf(UUID patientId) {
        jdbc.sql("DELETE FROM rag_query WHERE patient_id = :patient")
                .param("patient", patientId)
                .update();
    }

    /** @return how many */
    public int deleteAskedBefore(Instant time) {
        return jdbc.sql("DELETE FROM rag_query WHERE asked_at < :time")
                .param("time", time.atOffset(ZoneOffset.UTC))
                .update();
    }
}
