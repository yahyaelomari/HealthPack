package com.yahyaelomari.healthpack.document.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.document.config.StorageProperties;
import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.PatientName;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import com.yahyaelomari.healthpack.document.event.RenderPdf;
import com.yahyaelomari.healthpack.document.grpc.PatientClient;
import com.yahyaelomari.healthpack.document.repository.DocumentJobRepository;
import com.yahyaelomari.healthpack.document.repository.StoredDocumentRepository;
import com.yahyaelomari.healthpack.document.service.DocumentJobs;
import com.yahyaelomari.healthpack.document.service.DocumentMaker;
import com.yahyaelomari.healthpack.document.storage.DocumentLinks;
import com.yahyaelomari.healthpack.document.support.AbstractIntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/** From the list to the opened file, with a real database and a real object storage. */
@SpringBootTest(properties = "spring.rabbitmq.listener.simple.auto-startup=false")
@AutoConfigureMockMvc
class DocumentApiTest extends AbstractIntegrationTest {

    private static final UUID ME = UUID.randomUUID();
    private static final UUID SOMEONE_ELSE = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DocumentMaker maker;

    @Autowired
    private DocumentJobs starter;

    @Autowired
    private DocumentJobRepository jobs;

    @Autowired
    private StoredDocumentRepository documents;

    @Autowired
    private S3Presigner presigner;

    @Autowired
    private StorageProperties storage;

    @MockitoBean
    private PatientClient patients;

    @MockitoBean
    private LinkedPatientLookup lookup;

    @BeforeEach
    void iAmAPatient() {
        when(lookup.patientOf(any())).thenReturn(Optional.of(ME));
        when(patients.nameOf(any())).thenReturn(Optional.of(new PatientName("Pat Jones", "P-2026-000001")));
    }

    @AfterEach
    void leaveNothingBehind() {
        documents.deleteAll();
        jobs.deleteAll();
    }

    @Test
    void aPatientSeesTheirOwnDocumentsNewestFirst() throws Exception {
        StoredDocument older = documentOf(ME);
        StoredDocument newer = documentOf(ME);
        documentOf(SOMEONE_ELSE);

        mockMvc.perform(get("/api/v1/documents")
                        .param("patientId", ME.toString())
                        .with(role("PATIENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(newer.getId().toString()))
                .andExpect(jsonPath("$.content[1].id").value(older.getId().toString()))
                .andExpect(jsonPath("$.content[0].type").value("APPOINTMENT_CONFIRMATION"))
                .andExpect(jsonPath("$.content[0].pageCount").value(1))
                .andExpect(jsonPath("$.content[0].objectKey").doesNotExist());
    }

    @Test
    void theLinkOpensTheFileWithoutALogin() throws Exception {
        StoredDocument document = documentOf(ME);

        String answer = mockMvc.perform(
                        post("/api/v1/documents/{id}/link", document.getId()).with(role("PATIENT")))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(Instant.parse(JsonPath.read(answer, "$.expiresAt")))
                .isBetween(Instant.now(), Instant.now().plus(Duration.ofMinutes(5)));
        String url = JsonPath.read(answer, "$.url");
        HttpResponse<byte[]> file = open(URI.create(url));
        assertThat(file.statusCode()).isEqualTo(200);
        assertThat(file.body()).hasSize((int) document.getSizeBytes()).startsWith('%', 'P', 'D', 'F');
        assertThat(file.headers().firstValue("Content-Type")).contains("application/pdf");
        assertThat(file.headers().firstValue("Cache-Control")).contains("private, no-store");
        assertThat(file.headers().firstValue("Content-Disposition"))
                .contains("attachment; filename=\"appointment-confirmation.pdf\"");
        // The link is for this file only
        String other = documentOf(SOMEONE_ELSE).getObjectKey();
        assertThat(open(URI.create(url.replace(document.getObjectKey(), other))).statusCode())
                .isEqualTo(403);
    }

    @Test
    void aLinkStopsWorking() {
        StorageProperties hasty = new StorageProperties(
                storage.endpoint(),
                storage.publicEndpoint(),
                storage.region(),
                storage.bucket(),
                storage.accessKey(),
                storage.secretKey(),
                true,
                Duration.ofSeconds(1));
        URI link = new DocumentLinks(presigner, hasty).to(documentOf(ME)).url();

        await().atMost(Duration.ofSeconds(10)).until(() -> open(link).statusCode() == 403);
    }

    @Test
    void someoneElsesDocumentLooksLikeOneThatDoesNotExist() throws Exception {
        UUID theirs = documentOf(SOMEONE_ELSE).getId();

        mockMvc.perform(post("/api/v1/documents/{id}/link", theirs).with(role("PATIENT")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No document found with id " + theirs));
        mockMvc.perform(post("/api/v1/documents/{id}/link", UUID.randomUUID()).with(role("PATIENT")))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/documents/{id}/link", theirs).with(role("PRACTITIONER")))
                .andExpect(status().isOk());
    }

    @Test
    void anAdministratorFindsTheJobsThatFailed() throws Exception {
        documentOf(ME);
        RenderPdf hopeless = command(SOMEONE_ELSE);
        starter.accept(hopeless);
        starter.giveUp(hopeless.idempotencyKey());

        mockMvc.perform(get("/api/v1/documents/jobs").param("status", "FAILED").with(role("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].patientId").value(SOMEONE_ELSE.toString()))
                .andExpect(jsonPath("$.content[0].attempts").value(1))
                .andExpect(jsonPath("$.content[0].content").doesNotExist());
        mockMvc.perform(get("/api/v1/documents/jobs").with(role("ADMIN")))
                .andExpect(jsonPath("$.page.totalElements").value(2));
    }

    private StoredDocument documentOf(UUID patientId) {
        RenderPdf command = command(patientId);
        maker.make(command);
        UUID job = jobs.findByIdempotencyKey(command.idempotencyKey())
                .orElseThrow()
                .getId();
        return documents.findByJobId(job).orElseThrow();
    }

    private static HttpResponse<byte[]> open(URI link) throws IOException, InterruptedException {
        try (HttpClient browser = HttpClient.newHttpClient()) {
            return browser.send(HttpRequest.newBuilder(link).build(), HttpResponse.BodyHandlers.ofByteArray());
        }
    }

    private static RequestPostProcessor role(String role) {
        return jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static RenderPdf command(UUID patientId) {
        return new RenderPdf(
                "confirmation:" + UUID.randomUUID(),
                DocumentType.APPOINTMENT_CONFIRMATION,
                patientId,
                Map.of(
                        "practitioner", "Dr. Jamie Doe",
                        "startsAt", "2099-01-05T09:00:00Z",
                        "endsAt", "2099-01-05T09:30:00Z",
                        "timeZone", "Europe/Paris"));
    }
}
