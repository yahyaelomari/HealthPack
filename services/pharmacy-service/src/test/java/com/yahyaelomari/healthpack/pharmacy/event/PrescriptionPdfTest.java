package com.yahyaelomari.healthpack.pharmacy.event;

import static com.yahyaelomari.healthpack.pharmacy.support.TestData.NEVER_TOGETHER;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.NITROGLYCERIN;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.SILDENAFIL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.encounter.VisitLookup;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.pharmacy.api.dto.IssuePrescriptionRequest;
import com.yahyaelomari.healthpack.pharmacy.api.dto.IssuedPrescriptionResponse;
import com.yahyaelomari.healthpack.pharmacy.exception.ContraindicatedException;
import com.yahyaelomari.healthpack.pharmacy.grpc.InteractionClient;
import com.yahyaelomari.healthpack.pharmacy.repository.PrescriptionRepository;
import com.yahyaelomari.healthpack.pharmacy.service.PrescriptionService;
import com.yahyaelomari.healthpack.pharmacy.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What document-service gets for a prescription, compared with the example that its own test reads. */
@SpringBootTest(properties = "healthpack.pharmacy.zone=Europe/Paris")
class PrescriptionPdfTest extends AbstractIntegrationTest {

    private static final JsonMapper JSON = JsonMapper.shared();

    private final UUID patient = UUID.randomUUID();
    private final UUID practitioner = UUID.randomUUID();

    @Autowired
    private PrescriptionService service;

    @Autowired
    private PrescriptionRepository prescriptions;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private VisitLookup visits;

    @MockitoBean
    private CodeLookup codes;

    @MockitoBean
    private InteractionClient interactions;

    @BeforeEach
    void anOpenVisit() {
        when(visits.requireOpen(any()))
                .thenReturn(EncounterSummary.newBuilder()
                        .setPatientId(patient.toString())
                        .setPractitionerId(practitioner.toString())
                        .build());
        when(interactions.find(SILDENAFIL.code(), Set.of(NITROGLYCERIN.code()))).thenReturn(List.of(NEVER_TOGETHER));
        jdbc.sql("DELETE FROM outbox_message").update();
    }

    @AfterEach
    void leaveNothingBehind() {
        prescriptions.deleteAll();
        jdbc.sql("DELETE FROM outbox_message").update();
    }

    @Test
    void anIssuedPrescriptionBecomesADocument() throws IOException {
        IssuedPrescriptionResponse issued = issue(NITROGLYCERIN, null);

        assertThat(commands()).hasSize(1);
        JsonNode command = commands().getFirst();
        assertThat(command)
                .isEqualTo(JSON.readTree("""
                {"idempotencyKey": "prescription:%s", "type": "PRESCRIPTION", "patientId": "%s",
                 "content": {
                    "practitionerId": "%s", "drug": "nitroglycerin 0.4 MG Sublingual Tablet", "dosage": "1 a day",
                    "quantity": 30, "daysSupply": 15, "refills": 2, "issuedAt": "%s",
                    "timeZone": "Europe/Paris"}}""".formatted(issued.id(), patient, practitioner, issued.issuedAt())));
        JsonNode example =
                JSON.readTree(new ClassPathResource("messages/pdf-render-prescription.json").getInputStream());
        assertThat(command.propertyNames()).isEqualTo(example.propertyNames());
        assertThat(command.at("/content").propertyNames())
                .isEqualTo(example.at("/content").propertyNames());
    }

    @Test
    void aCancelledPrescriptionKeepsItsDocumentAndGetsNoSecondOne() {
        UUID id = issue(NITROGLYCERIN, null).id();

        service.cancel(id, "a private reason");

        assertThat(commands()).hasSize(1);
    }

    @Test
    void whatIsNotPrescribedHasNoDocument() {
        issue(NITROGLYCERIN, null);

        assertThatThrownBy(() -> issue(SILDENAFIL, null)).isInstanceOf(ContraindicatedException.class);

        assertThat(commands()).hasSize(1);
    }

    /** It is a note between professionals, and the patient reads the document. */
    @Test
    void theReasonForADangerousCombinationIsNotInTheDocument() {
        issue(NITROGLYCERIN, null);

        issue(SILDENAFIL, "a private reason", NITROGLYCERIN.code());

        assertThat(commands()).hasSize(2);
        assertThat(commands().toString()).doesNotContain("private reason", "eason");
    }

    private IssuedPrescriptionResponse issue(CodedConcept drug, String overrideReason, String... about) {
        when(codes.require(ConceptCategory.DRUG, drug.code())).thenReturn(drug);
        return service.issue(new IssuePrescriptionRequest(
                UUID.randomUUID(), drug.code(), "1 a day", 30, 15, 2, overrideReason, Set.of(about)));
    }

    private List<JsonNode> commands() {
        return jdbc
                .sql("SELECT data FROM outbox_message WHERE queue = 'pdf.render' ORDER BY position")
                .query(String.class)
                .list()
                .stream()
                .map(JSON::readTree)
                .toList();
    }
}
