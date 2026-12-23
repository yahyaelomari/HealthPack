package com.yahyaelomari.healthpack.document.repository;

import com.yahyaelomari.healthpack.document.domain.DocumentJob;
import com.yahyaelomari.healthpack.document.domain.JobStatus;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentJobRepository extends JpaRepository<DocumentJob, UUID> {

    Optional<DocumentJob> findByIdempotencyKey(String idempotencyKey);

    Page<DocumentJob> findByStatus(JobStatus status, Pageable pageable);
}
