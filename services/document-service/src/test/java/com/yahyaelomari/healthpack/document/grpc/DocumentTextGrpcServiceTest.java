package com.yahyaelomari.healthpack.document.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.PdfFile;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import com.yahyaelomari.healthpack.document.repository.DocumentJobRepository;
import com.yahyaelomari.healthpack.document.repository.StoredDocumentRepository;
import com.yahyaelomari.healthpack.document.service.DocumentJobs;
import com.yahyaelomari.healthpack.document.storage.DocumentStore;
import com.yahyaelomari.healthpack.document.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.document.support.TestDocuments;
import com.yahyaelomari.healthpack.document.support.TestPdf;
import com.yahyaelomari.healthpack.proto.document.DocumentTextServiceGrpc;
import com.yahyaelomari.healthpack.proto.document.DocumentTextServiceGrpc.DocumentTextServiceBlockingStub;
import com.yahyaelomari.healthpack.proto.document.GetDocumentTextRequest;
import com.yahyaelomari.healthpack.proto.document.GetDocumentTextResponse;
import com.yahyaelomari.healthpack.proto.document.ListDocumentsRequest;
import com.yahyaelomari.healthpack.proto.document.ListDocumentsResponse;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.grpc.client.interceptor.security.BearerTokenAuthenticationInterceptor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import software.amazon.awssdk.core.exception.SdkClientException;

/** The real server, asked over gRPC, with files in a real object storage. */
@SpringBootTest(
        properties = {
            "spring.autoconfigure.exclude=com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration",
            "spring.rabbitmq.listener.simple.auto-startup=false"
        })
@AutoConfigureTestGrpcTransport
@ExtendWith(OutputCaptureExtension.class)
class DocumentTextGrpcServiceTest extends AbstractIntegrationTest {

    private final UUID patient = UUID.randomUUID();

    @Autowired
    private GrpcChannelFactory channels;

    @Autowired
    private DocumentJobs starter;

    @Autowired
    private DocumentJobRepository jobs;

    @Autowired
    private StoredDocumentRepository documents;

    @MockitoSpyBean
    private DocumentStore store;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @AfterEach
    void leaveNothingBehind() {
        TestDocuments.deleteAll(documents, jobs);
    }

    @Test
    void theTextOfADocumentComesPageByPage(CapturedOutput log) {
        byte[] pdf = TestPdf.longLabReport();
        String id = stored(pdf, PdfFile.fingerprintOf(pdf)).getId().toString();

        GetDocumentTextResponse answer = textOf(id);

        assertThat(answer.getFound()).isTrue();
        assertThat(answer.getPatientId()).isEqualTo(patient.toString());
        assertThat(answer.getType()).isEqualTo("LAB_REPORT");
        assertThat(answer.getPagesCount()).isGreaterThan(1);
        assertThat(answer.getPages(0)).contains("Patient Pat Jones", "Value 1 ").doesNotContain("Value 60 ");
        assertThat(answer.getPagesList().getLast()).contains("Value 60 ").doesNotContain("Patient Pat Jones");
        assertThat(log).doesNotContain("Pat Jones", "Value 60");
    }

    @Test
    void anUnknownDocumentIsNotAnError() {
        assertThat(textOf(UUID.randomUUID().toString())).isEqualTo(GetDocumentTextResponse.getDefaultInstance());
    }

    /** An empty text would look like a document that says nothing, and nobody would ever ask again. */
    @Test
    void aFileThatIsGoneIsAnErrorAndNotAnEmptyText(CapturedOutput log) {
        String id = TestDocuments.stored(starter, documents, DocumentType.LAB_REPORT, patient, TestDocuments.anyFile())
                .getId()
                .toString();

        assertRefused(Status.Code.INTERNAL, () -> textOf(id));

        assertThat(log).contains("The file of document " + id + " is not in the storage");
    }

    @Test
    void aFileThatSomebodyChangedIsNotReadOut() {
        String id = stored(TestPdf.of("pdf-render-lab-report.json"), "0".repeat(64))
                .getId()
                .toString();

        assertRefused(Status.Code.INTERNAL, () -> textOf(id));
    }

    @Test
    void aFileThatIsNoPdfIsAnError() {
        byte[] file = "Pat Jones, in a file that is no PDF".getBytes(StandardCharsets.UTF_8);
        String id = stored(file, PdfFile.fingerprintOf(file)).getId().toString();

        assertRefused(Status.Code.INTERNAL, () -> textOf(id));
    }

    @Test
    void whileTheStorageIsDownItIsWorthAskingAgain() {
        byte[] pdf = TestPdf.of("pdf-render-lab-report.json");
        String id = stored(pdf, PdfFile.fingerprintOf(pdf)).getId().toString();
        doThrow(SdkClientException.create("connection refused")).when(store).find(any());

        assertRefused(Status.Code.UNAVAILABLE, () -> textOf(id));
    }

    @Test
    void aPatientsDocumentsComeOldestFirstAndNoneIsLeftOut() {
        List<String> all = new ArrayList<>();
        for (int i = 0; i < 101; i++) {
            all.add(TestDocuments.stored(starter, documents, DocumentType.INVOICE, patient, TestDocuments.anyFile())
                    .getId()
                    .toString());
        }
        TestDocuments.stored(starter, documents, DocumentType.INVOICE, UUID.randomUUID(), TestDocuments.anyFile());

        ListDocumentsResponse first = listAfter("");
        ListDocumentsResponse second = listAfter(first.getIdsList().getLast());

        assertThat(first.getIdsList()).isEqualTo(all.subList(0, 100));
        assertThat(first.getMore()).isTrue();
        assertThat(second.getIdsList()).isEqualTo(all.subList(100, 101));
        assertThat(second.getMore()).isFalse();
        assertThat(listAfter(all.getLast())).isEqualTo(ListDocumentsResponse.getDefaultInstance());
    }

    @Test
    void aListCanOnlyGoOnAfterADocumentOfTheSamePatient() {
        String someoneElses = TestDocuments.stored(
                        starter, documents, DocumentType.INVOICE, UUID.randomUUID(), TestDocuments.anyFile())
                .getId()
                .toString();
        String unknown = UUID.randomUUID().toString();

        assertRefused(Status.Code.INVALID_ARGUMENT, () -> listAfter(someoneElses));
        assertRefused(Status.Code.INVALID_ARGUMENT, () -> listAfter(unknown));
        assertRefused(Status.Code.INVALID_ARGUMENT, () -> listAfter("not-an-id"));
    }

    @Test
    void somethingElseThanAnIdIsTheCallersMistake() {
        assertRefused(Status.Code.INVALID_ARGUMENT, () -> textOf("not-an-id"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "PRACTITIONER", "ADMIN", "PHARMACIST"})
    void aPersonsTokenIsRefused(String role) {
        GetDocumentTextRequest text = GetDocumentTextRequest.newBuilder()
                .setId(UUID.randomUUID().toString())
                .build();
        ListDocumentsRequest list = ListDocumentsRequest.newBuilder()
                .setPatientId(patient.toString())
                .build();
        DocumentTextServiceBlockingStub stub = as(role);

        assertRefused(Status.Code.PERMISSION_DENIED, () -> stub.getDocumentText(text));
        assertRefused(Status.Code.PERMISSION_DENIED, () -> stub.listDocuments(list));
    }

    private StoredDocument stored(byte[] file, String sha256) {
        String key = "test/" + UUID.randomUUID() + ".pdf";
        store.put(key, file, PdfFile.fingerprintOf(file));
        return TestDocuments.stored(
                starter, documents, DocumentType.LAB_REPORT, patient, new PdfFile(key, sha256, file.length, 1, false));
    }

    private GetDocumentTextResponse textOf(String id) {
        return as("SERVICE")
                .getDocumentText(GetDocumentTextRequest.newBuilder().setId(id).build());
    }

    private ListDocumentsResponse listAfter(String id) {
        return as("SERVICE")
                .listDocuments(ListDocumentsRequest.newBuilder()
                        .setPatientId(patient.toString())
                        .setAfterId(id)
                        .build());
    }

    private DocumentTextServiceBlockingStub as(String role) {
        when(jwtDecoder.decode(role))
                .thenReturn(Jwt.withTokenValue(role)
                        .header("alg", "none")
                        .subject(role)
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .build());
        return DocumentTextServiceGrpc.newBlockingStub(channels.createChannel("document"))
                .withInterceptors(new BearerTokenAuthenticationInterceptor(role))
                .withDeadlineAfter(20, TimeUnit.SECONDS);
    }

    private static void assertRefused(Status.Code expected, Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        e -> assertThat(e.getStatus().getCode()).isEqualTo(expected));
    }
}
