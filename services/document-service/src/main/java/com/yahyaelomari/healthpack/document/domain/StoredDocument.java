package com.yahyaelomari.healthpack.document.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A finished document. It never changes: a correction is a new document. The file is in object storage. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // required by JPA
@Entity
@Table(name = "stored_document")
public class StoredDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "job_id", nullable = false, updatable = false)
    private UUID jobId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 50)
    private DocumentType type;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "object_key", nullable = false, updatable = false, length = 200)
    private String objectKey;

    /** The fingerprint of the file, to notice when it was changed in the storage. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "sha256", nullable = false, updatable = false, length = 64)
    private String sha256;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    @Column(name = "page_count", nullable = false, updatable = false)
    private int pageCount;

    /** It carries the clinic's digital signature. */
    @Column(name = "signed", nullable = false, updatable = false)
    private boolean signed;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public StoredDocument(DocumentJob job, PdfFile file) {
        this.jobId = Objects.requireNonNull(job.getId(), "the job must be saved first");
        this.type = job.getType();
        this.patientId = job.getPatientId();
        this.objectKey = Objects.requireNonNull(file.key(), "the file needs a key");
        this.sha256 = Objects.requireNonNull(file.sha256(), "the file needs a fingerprint");
        this.sizeBytes = file.sizeBytes();
        this.pageCount = file.pageCount();
        this.signed = file.signed();
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof StoredDocument other && id != null && id.equals(other.id));
    }

    @Override
    public int hashCode() {
        return StoredDocument.class.hashCode();
    }

    @Override
    public String toString() {
        return "StoredDocument{id=" + id + ", type=" + type + "}";
    }
}
