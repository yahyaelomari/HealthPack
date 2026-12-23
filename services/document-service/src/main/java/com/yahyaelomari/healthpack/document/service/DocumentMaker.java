package com.yahyaelomari.healthpack.document.service;

import com.yahyaelomari.healthpack.document.domain.DocumentContent;
import com.yahyaelomari.healthpack.document.domain.DocumentJob;
import com.yahyaelomari.healthpack.document.domain.PatientName;
import com.yahyaelomari.healthpack.document.domain.PdfFile;
import com.yahyaelomari.healthpack.document.event.RenderPdf;
import com.yahyaelomari.healthpack.document.exception.UnknownPatientException;
import com.yahyaelomari.healthpack.document.grpc.PatientClient;
import com.yahyaelomari.healthpack.document.storage.DocumentStore;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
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
        PatientName patient =
                patients.nameOf(job.getPatientId()).orElseThrow(() -> new UnknownPatientException(job.getPatientId()));
        DocumentContent content =
                json.convertValue(job.getContent(), job.getType().getContentType());
        byte[] pdf = renderer.render(job.getType(), patient, content);
        save(job.getId(), signer.isOn() ? signer.sign(pdf) : pdf);
    }

    private void save(UUID jobId, byte[] pdf) {
        String sha256 = sha256(pdf);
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

    private static String sha256(byte[] pdf) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Java has it
        }
    }
}
