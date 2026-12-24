package com.yahyaelomari.healthpack.ai.support;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** What is in the database, read with plain SQL and not with the code that is tested. */
public final class Stored {

    private final JdbcClient jdbc;

    public Stored(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<String> piecesOf(UUID patient) {
        return jdbc.sql("SELECT text FROM document_piece WHERE patient_id = ? ORDER BY document_id, position")
                .param(patient)
                .query(String.class)
                .list();
    }

    public List<Integer> pagesOf(UUID document) {
        return jdbc.sql("SELECT page FROM document_piece WHERE document_id = ? ORDER BY position")
                .param(document)
                .query(Integer.class)
                .list();
    }

    public int questionsOf(UUID patient) {
        return jdbc.sql("SELECT count(*) FROM rag_query WHERE patient_id = ?")
                .param(patient)
                .query(Integer.class)
                .single();
    }

    public int countedQuestionsOf(UUID patient) {
        return jdbc.sql("SELECT count(*) FROM asked_question WHERE patient_id = ?")
                .param(patient)
                .query(Integer.class)
                .single();
    }

    /** An answered question, as if it was asked some time ago. */
    public UUID question(UUID patient, String question, Instant askedAt) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                        INSERT INTO rag_query (id, patient_id, question, answer, citations, asked_at, answered_at)
                        VALUES (:id, :patient, :question, 'Invented answer.', CAST(:citations AS jsonb), :at, :at)""")
                .param("id", id)
                .param("patient", patient)
                .param("question", question)
                .param("citations", """
                        [{"documentId": "22222222-2222-4222-8222-222222222222", "page": 2, "quote": "invented"}]""")
                .param("at", askedAt.atOffset(ZoneOffset.UTC))
                .update();
        return id;
    }
}
