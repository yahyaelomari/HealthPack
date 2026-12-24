package com.yahyaelomari.healthpack.document.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.document.config.SigningProperties;
import com.yahyaelomari.healthpack.document.domain.DocumentJob;
import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.JobStatus;
import com.yahyaelomari.healthpack.document.domain.PatientName;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import com.yahyaelomari.healthpack.document.event.RenderPdf;
import com.yahyaelomari.healthpack.document.exception.ImpossibleDocumentException;
import com.yahyaelomari.healthpack.document.grpc.PatientClient;
import com.yahyaelomari.healthpack.document.grpc.PractitionerClient;
import com.yahyaelomari.healthpack.document.repository.DocumentJobRepository;
import com.yahyaelomari.healthpack.document.repository.StoredDocumentRepository;
import com.yahyaelomari.healthpack.document.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.document.support.SigningKey;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Object;

/** From a command to a file in a real object storage and a row in a real database. */
@SpringBootTest(properties = "spring.rabbitmq.listener.simple.auto-startup=false")
class DocumentMakerTest extends AbstractIntegrationTest {

    private static final String BUCKET = "healthpack-documents";
    private static final UUID PATIENT = UUID.randomUUID();
    private static final Optional<PatientName> NAME = Optional.of(new PatientName("Pat Jones", "P-2026-000001"));

    @Autowired
    private DocumentMaker maker;

    @Autowired
    private DocumentJobs starter;

    @Autowired
    private DocumentJobRepository jobs;

    @Autowired
    private StoredDocumentRepository documents;

    @Autowired
    private S3Client s3;

    @MockitoBean
    private PatientClient patients;

    @MockitoBean
    private PractitionerClient practitioners;

    @DynamicPropertySource
    static void signingKey(DynamicPropertyRegistry properties) throws IOException, InterruptedException {
        SigningProperties key = SigningKey.createIn(Files.createTempDirectory("signing"));
        properties.add("healthpack.pdf.signing.keystore", key::keystore);
        properties.add("healthpack.pdf.signing.password", key::password);
    }

    @AfterEach
    void leaveNothingBehind() {
        documents.deleteAll();
        jobs.deleteAll();
    }

    @Test
    void aCommandThatArrivesTwiceMakesOneDocument() throws Exception {
        when(patients.nameOf(PATIENT)).thenReturn(NAME);
        RenderPdf command = command(PATIENT);

        maker.make(command);
        maker.make(command);

        DocumentJob job = jobs.findByIdempotencyKey(command.idempotencyKey()).orElseThrow();
        assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETE);
        assertThat(job.getAttempts()).isEqualTo(1);

        StoredDocument document = documents.findByJobId(job.getId()).orElseThrow();
        var file = s3.getObjectAsBytes(request -> request.bucket(BUCKET).key(document.getObjectKey()));
        GetObjectResponse answer = file.response();
        assertThat(answer.contentType()).isEqualTo("application/pdf");
        assertThat(file.asByteArray()).startsWith('%', 'P', 'D', 'F').hasSize((int) document.getSizeBytes());
        assertThat(document.getSha256())
                .isEqualTo(HexFormat.of()
                        .formatHex(MessageDigest.getInstance("SHA-256").digest(file.asByteArray())));
        assertThat(document.getPageCount()).isEqualTo(1);
        assertThat(document.getPatientId()).isEqualTo(PATIENT);
        assertThat(document.isSigned()).isTrue();
        assertThat(filesOf(job)).containsExactly(document.getObjectKey());
    }

    /** The service stopped after the document was saved and before it had cleaned up. Then the command comes again. */
    @Test
    void whatAnEarlierTryLeftBehindIsRemovedWhenTheCommandComesAgain() {
        when(patients.nameOf(PATIENT)).thenReturn(NAME);
        RenderPdf command = command(PATIENT);
        maker.make(command);
        DocumentJob job = jobs.findByIdempotencyKey(command.idempotencyKey()).orElseThrow();
        s3.putObject(
                request -> request.bucket(BUCKET).key(job.getId() + "/of-an-earlier-try.pdf"),
                RequestBody.fromString("an older version"));

        maker.make(command);

        assertThat(filesOf(job))
                .containsExactly(
                        documents.findByJobId(job.getId()).orElseThrow().getObjectKey());
    }

    @Test
    void twoCopiesOfTheServiceAtTheSameMomentLeaveOneDocumentAndOneFile() throws Exception {
        RenderPdf command = command(PATIENT);
        when(patients.nameOf(PATIENT)).thenReturn(NAME);
        maker.make(command(PATIENT)); // so that the bucket is there
        // Both have found the job unfinished before either goes on
        CyclicBarrier bothAreHere = new CyclicBarrier(2);
        when(patients.nameOf(PATIENT)).thenAnswer(call -> {
            bothAreHere.await(30, TimeUnit.SECONDS);
            return NAME;
        });
        starter.accept(command);

        CompletableFuture.allOf(
                        CompletableFuture.runAsync(() -> maker.make(command)),
                        CompletableFuture.runAsync(() -> maker.make(command)))
                .get(60, TimeUnit.SECONDS);

        DocumentJob job = jobs.findByIdempotencyKey(command.idempotencyKey()).orElseThrow();
        assertThat(job.getStatus()).isEqualTo(JobStatus.COMPLETE);
        assertThat(filesOf(job))
                .containsExactly(
                        documents.findByJobId(job.getId()).orElseThrow().getObjectKey());
    }

    @Test
    void whatAnEarlierTryLeftBehindIsRemoved() {
        when(patients.nameOf(PATIENT)).thenReturn(NAME);
        RenderPdf command = command(PATIENT);
        maker.make(command(PATIENT)); // so that the bucket is there
        DocumentJob job = starter.accept(command);
        s3.putObject(request -> request.bucket(BUCKET).key(job.getId() + "/old.pdf"), RequestBody.fromString("old"));

        maker.make(command);

        assertThat(filesOf(job))
                .containsExactly(
                        documents.findByJobId(job.getId()).orElseThrow().getObjectKey());
    }

    @Test
    void withoutAPatientThereIsNoDocument() {
        when(patients.nameOf(any())).thenReturn(Optional.empty());
        RenderPdf command = command(UUID.randomUUID());

        assertThatThrownBy(() -> maker.make(command)).isInstanceOf(ImpossibleDocumentException.class);

        assertThat(jobs.findByIdempotencyKey(command.idempotencyKey())
                        .orElseThrow()
                        .getStatus())
                .isEqualTo(JobStatus.PENDING);
        assertThat(documents.count()).isZero();
    }

    @Test
    void aPrescriptionThatNobodyWroteIsNotPrinted() {
        when(patients.nameOf(PATIENT)).thenReturn(NAME);
        when(practitioners.nameOf(any())).thenReturn(Optional.empty());
        UUID nobody = UUID.randomUUID();
        RenderPdf command = new RenderPdf(
                "prescription:" + UUID.randomUUID(),
                DocumentType.PRESCRIPTION,
                PATIENT,
                Map.of(
                        "practitionerId", nobody.toString(),
                        "drug", "A drug",
                        "dosage", "Once a day",
                        "quantity", 7,
                        "daysSupply", 7,
                        "refills", 0,
                        "issuedAt", "2099-01-11T14:20:00Z",
                        "timeZone", "Europe/Paris"));

        assertThatThrownBy(() -> maker.make(command))
                .isInstanceOf(ImpossibleDocumentException.class)
                .hasMessageContaining(nobody.toString());

        assertThat(documents.count()).isZero();
    }

    /** Better no invoice than one with €0.00 on it. */
    @ParameterizedTest
    @CsvSource(
            value = {"totalCents, null", "totalCents, 65.5", "currency, EURO", "dueOn, null", "lines, null"},
            nullValues = "null")
    void anInvoiceThatLacksSomethingIsNotMadeUp(String field, String value) {
        when(patients.nameOf(PATIENT)).thenReturn(NAME);
        Map<String, Object> content = new HashMap<>(Map.of(
                "number", "2099-000001",
                "issuedOn", "2099-01-12",
                "dueOn", "2099-02-11",
                "currency", "EUR",
                "lines", List.of(Map.of("description", "Visit", "quantity", 1, "unitCents", 6500, "totalCents", 6500)),
                "totalCents", 6500,
                "timeZone", "Europe/Paris"));
        content.remove(field);
        if (value != null) {
            content.put(field, "totalCents".equals(field) ? Double.valueOf(value) : value);
        }
        RenderPdf command = new RenderPdf("invoice:" + UUID.randomUUID(), DocumentType.INVOICE, PATIENT, content);

        assertThatThrownBy(() -> maker.make(command)).isInstanceOf(ImpossibleDocumentException.class);

        assertThat(documents.count()).isZero();
    }

    private List<String> filesOf(DocumentJob job) {
        return s3.listObjectsV2(request -> request.bucket(BUCKET).prefix(job.getId() + "/")).contents().stream()
                .map(S3Object::key)
                .toList();
    }

    private static RenderPdf command(UUID patientId) {
        return new RenderPdf(
                "appointment-confirmation:" + UUID.randomUUID() + ":0",
                DocumentType.APPOINTMENT_CONFIRMATION,
                patientId,
                Map.of(
                        "practitioner", "Dr. Jamie Doe",
                        "startsAt", "2099-01-05T09:00:00Z",
                        "endsAt", "2099-01-05T09:30:00Z",
                        "timeZone", "Europe/Paris"));
    }
}
