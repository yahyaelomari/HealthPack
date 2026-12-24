package com.yahyaelomari.healthpack.ai.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * What a patient asked and what the answer was, both without identifiers. Only for reading: QuestionLog writes these
 * rows with SQL, because it matters whether a row is still there.
 */
@Getter
@Immutable
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "rag_query")
public class RagQuery {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "patient_id", nullable = false)
    private UUID patientId;

    /** Null until the answer is complete, like everything below but the time it was asked. */
    @Column(name = "question")
    private String question;

    @Column(name = "answer")
    private String answer;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "citations")
    private List<Citation> citations;

    @Column(name = "asked_at", nullable = false)
    private Instant askedAt;

    @Column(name = "answered_at")
    private Instant answeredAt;

    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof RagQuery query && id != null && id.equals(query.id));
    }

    @Override
    public int hashCode() {
        return RagQuery.class.hashCode();
    }

    @Override
    public String toString() {
        return "RagQuery{id=" + id + ", patientId=" + patientId + "}";
    }
}
