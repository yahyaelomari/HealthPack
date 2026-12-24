package com.yahyaelomari.healthpack.document.service;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.document.domain.DocumentJob;
import com.yahyaelomari.healthpack.document.domain.PdfFile;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import com.yahyaelomari.healthpack.document.event.DocumentFacts;
import com.yahyaelomari.healthpack.document.event.RenderPdf;
import com.yahyaelomari.healthpack.document.repository.DocumentJobRepository;
import com.yahyaelomari.healthpack.document.repository.StoredDocumentRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What is known about each job. Short transactions, so none is open while a file is made or uploaded. */
@Service
@Transactional
@RequiredArgsConstructor
public class DocumentJobs {

    private final DocumentJobRepository jobs;
    private final StoredDocumentRepository documents;
    private final DocumentFacts facts;

    /** @return a new job, or the one that an earlier copy of the command has started */
    public DocumentJob accept(RenderPdf command) {
        return jobs.findByIdempotencyKey(command.idempotencyKey())
                .orElseGet(() -> jobs.saveAndFlush(DocumentJob.builder()
                        .idempotencyKey(command.idempotencyKey())
                        .type(command.type())
                        .patientId(command.patientId())
                        .content(command.content())
                        .correlationId(CorrelationId.current())
                        .build()));
    }

    /** Fails when another copy of the service has completed the same job in the meantime. */
    public void complete(UUID jobId, PdfFile file) {
        DocumentJob job = jobs.findById(jobId).orElseThrow();
        StoredDocument document = documents.saveAndFlush(new StoredDocument(job, file));
        job.complete();
        facts.stored(document);
    }

    /** One try didn't work. Another one follows. */
    public void tryFailed(String idempotencyKey) {
        jobs.findByIdempotencyKey(idempotencyKey)
                .filter(job -> !job.isComplete())
                .ifPresent(DocumentJob::tryFailed);
    }

    /** The last try didn't work either. */
    public void giveUp(String idempotencyKey) {
        jobs.findByIdempotencyKey(idempotencyKey)
                .filter(job -> !job.isComplete())
                .ifPresent(DocumentJob::giveUp);
    }

    @Transactional(readOnly = true)
    public String storedKeyOf(UUID jobId) {
        return documents.findByJobId(jobId).orElseThrow().getObjectKey();
    }
}
