package com.yahyaelomari.healthpack.document.service;

import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.document.api.dto.DocumentResponse;
import com.yahyaelomari.healthpack.document.api.dto.DownloadLink;
import com.yahyaelomari.healthpack.document.api.dto.JobResponse;
import com.yahyaelomari.healthpack.document.domain.DocumentJob;
import com.yahyaelomari.healthpack.document.domain.JobStatus;
import com.yahyaelomari.healthpack.document.exception.DocumentNotFoundException;
import com.yahyaelomari.healthpack.document.repository.DocumentJobRepository;
import com.yahyaelomari.healthpack.document.repository.StoredDocumentRepository;
import com.yahyaelomari.healthpack.document.storage.DocumentLinks;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

/** Single reads, each with a transaction of its own in the repository. */
@Service
@RequiredArgsConstructor
public class DocumentQueries {

    private final StoredDocumentRepository documents;
    private final DocumentJobRepository jobs;
    private final DocumentLinks links;
    private final PatientAccess patientAccess;

    public Page<DocumentResponse> ofPatient(UUID patientId, Pageable pageable) {
        return documents.findByPatientId(patientId, pageable).map(DocumentResponse::of);
    }

    /** No transaction here: asking identity-service whose record this is must not hold a database connection. */
    public DownloadLink linkTo(UUID id) {
        return documents
                .findById(id)
                .filter(document -> patientAccess.allows(document.getPatientId()))
                .map(links::to)
                .orElseThrow(() -> new DocumentNotFoundException(id));
    }

    public Page<JobResponse> jobs(JobStatus status, Pageable pageable) {
        Page<DocumentJob> found = status == null ? jobs.findAll(pageable) : jobs.findByStatus(status, pageable);
        return found.map(JobResponse::of);
    }
}
