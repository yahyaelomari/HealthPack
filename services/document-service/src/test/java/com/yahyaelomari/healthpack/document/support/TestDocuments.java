package com.yahyaelomari.healthpack.document.support;

import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.PdfFile;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import com.yahyaelomari.healthpack.document.event.RenderPdf;
import com.yahyaelomari.healthpack.document.repository.DocumentJobRepository;
import com.yahyaelomari.healthpack.document.repository.StoredDocumentRepository;
import com.yahyaelomari.healthpack.document.service.DocumentJobs;
import java.util.Map;
import java.util.UUID;

/** Finished documents without the work of making them: what is in the database, and any file or none in the storage. */
public final class TestDocuments {

    private TestDocuments() {}

    public static StoredDocument stored(
            DocumentJobs jobs, StoredDocumentRepository documents, DocumentType type, UUID patientId, PdfFile file) {
        return stored(jobs, documents, type, patientId, Map.of(), file);
    }

    /** @param content what the sender wrote into the command */
    public static StoredDocument stored(
            DocumentJobs jobs,
            StoredDocumentRepository documents,
            DocumentType type,
            UUID patientId,
            Map<String, Object> content,
            PdfFile file) {
        RenderPdf command = new RenderPdf("test:" + UUID.randomUUID(), type, patientId, content);
        UUID job = jobs.accept(command).getId();
        jobs.complete(job, file);
        return documents.findByJobId(job).orElseThrow();
    }

    /** A file that nobody opens. */
    public static PdfFile anyFile() {
        return new PdfFile("test/" + UUID.randomUUID() + ".pdf", "0".repeat(64), 1, 1, false);
    }

    public static void deleteAll(StoredDocumentRepository documents, DocumentJobRepository jobs) {
        documents.deleteAll();
        jobs.deleteAll();
    }
}
