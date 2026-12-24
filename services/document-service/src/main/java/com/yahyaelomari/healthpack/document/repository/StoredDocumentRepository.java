package com.yahyaelomari.healthpack.document.repository;

import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Window;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoredDocumentRepository extends JpaRepository<StoredDocument, UUID> {

    Optional<StoredDocument> findByJobId(UUID jobId);

    Page<StoredDocument> findByPatientIdAndTypeIn(UUID patientId, Collection<DocumentType> types, Pageable pageable);

    /** Starts behind a certain document and not at a page number, so nothing is skipped when a new one arrives. */
    Window<StoredDocument> findFirst100ByPatientIdOrderByCreatedAtAscIdAsc(UUID patientId, ScrollPosition after);
}
