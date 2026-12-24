package com.yahyaelomari.healthpack.document.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.common.security.IdentityUnavailableException;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.repository.DocumentJobRepository;
import com.yahyaelomari.healthpack.document.repository.StoredDocumentRepository;
import com.yahyaelomari.healthpack.document.service.DocumentJobs;
import com.yahyaelomari.healthpack.document.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.document.support.TestDocuments;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Who sees which type of document. One patient has one of each. */
@SpringBootTest(properties = "spring.rabbitmq.listener.simple.auto-startup=false")
@AutoConfigureMockMvc
class DocumentAccessTest extends AbstractIntegrationTest {

    private static final UUID PATIENT = UUID.randomUUID();

    private final Map<DocumentType, UUID> ids = new EnumMap<>(DocumentType.class);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DocumentJobs starter;

    @Autowired
    private DocumentJobRepository jobs;

    @Autowired
    private StoredDocumentRepository documents;

    @MockitoBean
    private LinkedPatientLookup logins;

    @BeforeEach
    void oneOfEach() {
        for (DocumentType type : DocumentType.values()) {
            ids.put(type, documentOf(PATIENT, type));
        }
        when(logins.patientOf(any())).thenReturn(Optional.of(PATIENT));
    }

    @AfterEach
    void leaveNothingBehind() {
        TestDocuments.deleteAll(documents, jobs);
    }

    @ParameterizedTest(name = "{0}: patient {1}, practitioner {2}, admin {3}, pharmacist {4}")
    @CsvSource({
        "APPOINTMENT_CONFIRMATION, true, true,  true,  false",
        "LAB_REPORT,               true, true,  false, false",
        "PRESCRIPTION,             true, true,  false, true",
        "INVOICE,                  true, false, true,  false",
        "RECEIPT,                  true, false, true,  false",
    })
    void eachRoleSeesItsTypes(
            DocumentType type, boolean patient, boolean practitioner, boolean admin, boolean pharmacist)
            throws Exception {
        assertVisible(type, "PATIENT", patient);
        assertVisible(type, "PRACTITIONER", practitioner);
        assertVisible(type, "ADMIN", admin);
        assertVisible(type, "PHARMACIST", pharmacist);
    }

    @ParameterizedTest
    @CsvSource({"PATIENT, 5", "PRACTITIONER, 3", "ADMIN, 3", "PHARMACIST, 1"})
    void theTotalDoesNotTellThatThereIsMore(String role, int total) throws Exception {
        mockMvc.perform(get("/api/v1/documents")
                        .param("patientId", PATIENT.toString())
                        .param("size", "1")
                        .with(login(role)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(total))
                .andExpect(jsonPath("$.page.totalPages").value(total));
    }

    @Test
    void whatSomeoneMayNotSeeLooksLikeWhatDoesNotExist() throws Exception {
        UUID report = ids.get(DocumentType.LAB_REPORT);

        mockMvc.perform(post("/api/v1/documents/{id}/link", report).with(login("ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No document found with id " + report));
    }

    @Test
    void whoWorksHereAndIsAPatientTooSeesOnlyTheirOwnInvoices() throws Exception {
        UUID someoneElse = UUID.randomUUID();
        UUID theirInvoice = documentOf(someoneElse, DocumentType.INVOICE);
        documentOf(someoneElse, DocumentType.LAB_REPORT);
        RequestPostProcessor both = login("PRACTITIONER", "PATIENT");

        assertThat(typesInListOf(PATIENT, both)).containsExactlyInAnyOrder(namesOfAllTypes());
        assertThat(typesInListOf(someoneElse, both)).containsExactly("LAB_REPORT");
        assertThat(linkStatus(theirInvoice, both)).isEqualTo(404);
    }

    @Test
    void aPatientWhoseLoginIsNotLinkedYetSeesNothing() throws Exception {
        when(logins.patientOf(any())).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/documents")
                        .param("patientId", PATIENT.toString())
                        .with(login("PATIENT")))
                .andExpect(status().isForbidden());
        assertThat(linkStatus(ids.get(DocumentType.RECEIPT), login("PATIENT"))).isEqualTo(404);
    }

    @Test
    void whenNobodyKnowsWhoTheLoginIsThePatientHasToWaitAndStaffDoNot() throws Exception {
        when(logins.patientOf(any())).thenThrow(new IdentityUnavailableException(null));

        assertThat(linkStatus(ids.get(DocumentType.RECEIPT), login("PATIENT"))).isEqualTo(503);
        assertThat(linkStatus(ids.get(DocumentType.RECEIPT), login("ADMIN"))).isEqualTo(200);
    }

    private void assertVisible(DocumentType type, String role, boolean visible) throws Exception {
        assertThat(typesInListOf(PATIENT, login(role)).contains(type.name()))
                .as("in the list of " + role)
                .isEqualTo(visible);
        assertThat(linkStatus(ids.get(type), login(role)))
                .as("link for " + role)
                .isEqualTo(visible ? 200 : 404);
    }

    private List<String> typesInListOf(UUID patientId, RequestPostProcessor login) throws Exception {
        String answer = mockMvc.perform(get("/api/v1/documents")
                        .param("patientId", patientId.toString())
                        .with(login))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(answer, "$.content[*].type");
    }

    private int linkStatus(UUID id, RequestPostProcessor login) throws Exception {
        return mockMvc.perform(post("/api/v1/documents/{id}/link", id).with(login))
                .andReturn()
                .getResponse()
                .getStatus();
    }

    private UUID documentOf(UUID patientId, DocumentType type) {
        return TestDocuments.stored(starter, documents, type, patientId, TestDocuments.anyFile())
                .getId();
    }

    private static String[] namesOfAllTypes() {
        return Arrays.stream(DocumentType.values()).map(Enum::name).toArray(String[]::new);
    }

    private static RequestPostProcessor login(String... roles) {
        return jwt().authorities(Arrays.stream(roles)
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role))
                .toList());
    }
}
