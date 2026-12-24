package com.yahyaelomari.healthpack.ai.repository;

import com.yahyaelomari.healthpack.ai.domain.Piece;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The documents of all patients in pieces, each with its vector. */
@Repository
@RequiredArgsConstructor
public class DocumentPieces {

    private final JdbcClient jdbc;
    private final JdbcTemplate batches;

    /** @param vectors one for each piece, in the same order */
    public void add(UUID patientId, List<Piece> pieces, List<float[]> vectors) {
        List<Object[]> rows = IntStream.range(0, pieces.size())
                .mapToObj(position -> {
                    Piece piece = pieces.get(position);
                    return new Object[] {
                        piece.documentId(), position, patientId, piece.page(), piece.text(), text(vectors.get(position))
                    };
                })
                .toList();
        batches.batchUpdate("""
                INSERT INTO document_piece (document_id, position, patient_id, page, text, embedding)
                VALUES (?, ?, ?, ?, ?, CAST(? AS vector))""", rows);
    }

    public boolean hasDocument(UUID documentId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM document_piece WHERE document_id = :document)")
                .param("document", documentId)
                .query(Boolean.class)
                .single();
    }

    /**
     * The pieces that are closest to the question, the closest first. PostgreSQL compares the question with every piece
     * of the patient. That is exact, and fast because one patient has few of them (ADR 17).
     *
     * @param patientId always needed: nobody's question may ever find a piece of somebody else
     * @param leastSimilarity from -1 to 1
     */
    public List<Piece> findSimilar(UUID patientId, float[] question, int most, double leastSimilarity) {
        // <=> is the cosine distance, from 0 for the same direction to 2 for the opposite
        return jdbc.sql("""
                        SELECT document_id, page, text
                        FROM document_piece
                        WHERE patient_id = :patient AND embedding <=> CAST(:question AS vector) <= :farthest
                        ORDER BY embedding <=> CAST(:question AS vector), document_id, position
                        LIMIT :most""")
                .param("patient", patientId)
                .param("question", text(question))
                .param("farthest", 1 - leastSimilarity)
                .param("most", most)
                .query(Piece.class)
                .list();
    }

    public void deleteDocument(UUID documentId) {
        jdbc.sql("DELETE FROM document_piece WHERE document_id = :document")
                .param("document", documentId)
                .update();
    }

    public void deleteAllOf(UUID patientId) {
        jdbc.sql("DELETE FROM document_piece WHERE patient_id = :patient")
                .param("patient", patientId)
                .update();
    }

    /** As pgvector reads it: [0.1, 0.2] */
    private static String text(float[] vector) {
        return Arrays.toString(vector);
    }
}
