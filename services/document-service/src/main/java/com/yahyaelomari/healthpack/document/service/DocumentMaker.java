package com.yahyaelomari.healthpack.document.service;

import com.yahyaelomari.healthpack.document.domain.DocumentContent;
import com.yahyaelomari.healthpack.document.domain.DocumentJob;
import com.yahyaelomari.healthpack.document.domain.PatientName;
import com.yahyaelomari.healthpack.document.domain.PdfFile;
import com.yahyaelomari.healthpack.document.event.RenderPdf;
import com.yahyaelomari.healthpack.document.exception.ImpossibleDocumentException;
import com.yahyaelomari.healthpack.document.grpc.PatientClient;
import com.yahyaelomari.healthpack.document.grpc.PractitionerClient;
import com.yahyaelomari.healthpack.document.storage.DocumentStore;
import jakarta.annotation.Nullable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Makes the document a command asks for, and stores it. However often the command arrives, there is one
 * document in the end: the database allows one per job, and the files that lost are removed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentMaker {

    private final DocumentJobs jobs;
    private final PatientClient patients;
    private final PractitionerClient practitioners;
    private final PdfRenderer renderer;
    private final PdfSigner signer;
    private final DocumentStore store;
    private final JsonMapper json;

    public void make(RenderPdf command) {
        DocumentJob job = jobs.accept(command);
        if (job.isComplete()) {
            log.info("Document job {} was already complete", job.getId());
            return;
        }
        DocumentContent content = contentOf(job);
        PatientName patient = patients.nameOf(job.getPatientId())
                .orElseThrow(() -> new ImpossibleDocumentException("No patient found with id " + job.getPatientId()));
        byte[] pdf = renderer.render(job.getType(), patient, nameOf(content.practitionerId()), content);
        save(job.getId(), signer.isOn() ? signer.sign(pdf) : pdf);
    }

    @Nullable
    private String nameOf(@Nullable UUID practitionerId) {
        if (practitionerId == null) {
            return null;
        }
        return practitioners
                .nameOf(practitionerId)
                .orElseThrow(
                        () -> new ImpossibleDocumentException("No practitioner found with id " + practitionerId));
    }

    private DocumentContent contentOf(DocumentJob job) {
        try {
            return json.convertValue(job.getContent(), job.getType().getContentType());
        } catch (JacksonException e) {
            // Without the cause, because it can quote the content
            throw new ImpossibleDocumentException("Job " + job.getId() + " lacks something its document needs");
        }
    }

    private void save(UUID jobId, byte[] pdf) {
        String sha256 = PdfFile.fingerprintOf(pdf);
        // The fingerprint is in the name, so two versions of one document can never overwrite each other
        String key = jobId + "/" + sha256 + ".pdf";
        store.put(key, pdf, sha256);
        try {
            jobs.complete(jobId, new PdfFile(key, sha256, pdf.length, pagesIn(pdf), signer.isOn()));
        } catch (DataIntegrityViolationException | OptimisticLockingFailureException e) {
            log.info("Document job {} was completed by another copy of this service", jobId);
        }
        // Also what an earlier try left behind when it stopped halfway
        store.deleteAllExcept(jobs.storedKeyOf(jobId), jobId + "/");
    }

    private static int pagesIn(byte[] pdf) {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return document.getNumberOfPages();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
