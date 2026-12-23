package com.yahyaelomari.healthpack.document.repository;

import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoredDocumentRepository extends JpaRepository<StoredDocument, UUID> {

    Optional<StoredDocument> findByJobId(UUID jobId);
}
