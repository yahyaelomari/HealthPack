package com.yahyaelomari.healthpack.pharmacy.service;

import static com.yahyaelomari.healthpack.pharmacy.support.TestData.NEVER_TOGETHER;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.NITROGLYCERIN;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.SILDENAFIL;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.WARFARIN;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.prescription;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.yahyaelomari.healthpack.common.encounter.VisitLookup;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.pharmacy.domain.Interaction;
import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import com.yahyaelomari.healthpack.pharmacy.domain.PrescriptionStatus;
import com.yahyaelomari.healthpack.pharmacy.domain.Severity;
import com.yahyaelomari.healthpack.pharmacy.event.PrescriptionFacts;
import com.yahyaelomari.healthpack.pharmacy.grpc.InteractionClient;
import com.yahyaelomari.healthpack.pharmacy.repository.DispenseRepository;
import com.yahyaelomari.healthpack.pharmacy.repository.PatientLock;
import com.yahyaelomari.healthpack.pharmacy.repository.PrescriptionRepository;
import com.yahyaelomari.healthpack.pharmacy.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Two requests at the worst possible moment: the second one comes when the first one is saved, but not committed. Not
 * left to luck: the first one only commits when the second one waits for it in PostgreSQL, or is through already.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AtTheSameMomentTest extends AbstractIntegrationTest {

    private final UUID visit = UUID.randomUUID();
    private final UUID patient = UUID.randomUUID();
    private final AtomicReference<CompletableFuture<MockHttpServletResponse>> second = new AtomicReference<>();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PrescriptionRepository prescriptions;

    @Autowired
    private DispenseRepository dispenses;

    @Autowired
    private PatientLock patientLock;

    @Autowired
    private TransactionTemplate transaction;

    @Autowired
    private JdbcClient jdbc;

    @MockitoSpyBean
    private PrescriptionFacts facts;

    @MockitoBean
    private VisitLookup visits;

    @MockitoBean
    private CodeLookup codes;

    @MockitoBean
    private InteractionClient interactions;

    @BeforeEach
    void anOpenVisit() {
        when(visits.requireOpen(visit))
                .thenReturn(EncounterSummary.newBuilder()
                        .setPatientId(patient.toString())
                        .setPractitionerId(UUID.randomUUID().toString())
                        .build());
        for (CodedConcept drug : List.of(NITROGLYCERIN, SILDENAFIL, WARFARIN)) {
            when(codes.require(ConceptCategory.DRUG, drug.code())).thenReturn(drug);
        }
        when(interactions.find(SILDENAFIL.code(), Set.of(NITROGLYCERIN.code()))).thenReturn(List.of(NEVER_TOGETHER));
    }

    @AfterEach
    void leaveNothingBehind() {
        dispenses.deleteAll();
        prescriptions.deleteAll();
    }

    @Test
    void twoDrugsThatMustNotBeTakenTogetherAreNotBothPrescribed() {
        whenTheFirstOneIsSavedSend(issue(SILDENAFIL)).issued(any());

        assertThat(send(issue(NITROGLYCERIN)).getStatus()).isEqualTo(201);

        assertThat(second.get().join().getStatus()).isEqualTo(422);
        assertThat(prescriptions.findAll()).extracting(Prescription::getCode).containsExactly(NITROGLYCERIN.code());
        // It was found harmless at first, and only the second look knew better
        verify(interactions).find(SILDENAFIL.code(), Set.of());
    }

    /** The reason was written when nobody knew of the nitroglycerin yet. */
    @Test
    void aReasonDoesNotCoverADrugThatIsPrescribedMeanwhile() {
        prescriptions.saveAndFlush(prescription(patient, WARFARIN, 0));
        Interaction known =
                new Interaction(Severity.CONTRAINDICATED, "Invented.", "sildenafil", WARFARIN.code(), "warfarin");
        when(interactions.find(SILDENAFIL.code(), Set.of(WARFARIN.code()))).thenReturn(List.of(known));
        when(interactions.find(SILDENAFIL.code(), Set.of(WARFARIN.code(), NITROGLYCERIN.code())))
                .thenReturn(List.of(NEVER_TOGETHER, known));
        whenTheFirstOneIsSavedSend(issue(SILDENAFIL, """
                        , "overrideReason": "warfarin was stopped", "overrideDrugs": ["%s"]""".formatted(WARFARIN.code())))
                .issued(any());

        assertThat(send(issue(NITROGLYCERIN)).getStatus()).isEqualTo(201);

        assertThat(second.get().join().getStatus()).isEqualTo(422);
        assertThat(prescriptions.findAll())
                .extracting(Prescription::getCode)
                .containsExactlyInAnyOrder(WARFARIN.code(), NITROGLYCERIN.code());
    }

    @Test
    void theSameDrugIsPrescribedOnce() {
        whenTheFirstOneIsSavedSend(issue(WARFARIN)).issued(any());

        assertThat(send(issue(WARFARIN)).getStatus()).isEqualTo(201);

        assertThat(second.get().join().getStatus()).isEqualTo(409);
        assertThat(prescriptions.count()).isEqualTo(1);
    }

    @Test
    void harmlessDrugsAreBothPrescribed() {
        whenTheFirstOneIsSavedSend(issue(WARFARIN)).issued(any());

        assertThat(send(issue(NITROGLYCERIN)).getStatus()).isEqualTo(201);

        assertThat(second.get().join().getStatus()).isEqualTo(201);
        verify(interactions).find(WARFARIN.code(), Set.of(NITROGLYCERIN.code()));
    }

    @Test
    void ofTwoPharmacistsOneWins() {
        UUID id = saved();
        whenTheFirstOneIsSavedSend(dispense(id, UUID.randomUUID())).dispensed(any());

        assertThat(send(dispense(id, UUID.randomUUID())).getStatus()).isEqualTo(200);

        assertThat(second.get().join().getStatus()).isEqualTo(409);
        assertThat(timesDispensed(id)).isEqualTo(1);
        assertThat(dispenses.count()).isEqualTo(1);
    }

    @Test
    void aDoubleClickHandsOutOnceAndGetsOneAnswer() throws Exception {
        UUID id = saved();
        UUID key = UUID.randomUUID();
        whenTheFirstOneIsSavedSend(dispense(id, key)).dispensed(any());

        MockHttpServletResponse first = send(dispense(id, key));

        assertThat(second.get().join().getStatus()).isEqualTo(200);
        assertThat(second.get().join().getContentAsString()).isEqualTo(first.getContentAsString());
        assertThat(timesDispensed(id)).isEqualTo(1);
        assertThat(dispenses.count()).isEqualTo(1);
    }

    @Test
    void whatIsBeingHandedOutIsNotCancelledUnnoticed() {
        UUID id = saved();
        whenTheFirstOneIsSavedSend(as("PRACTITIONER", post("/api/v1/prescriptions/{id}/cancel", id))
                        .contentType("application/json")
                        .content("""
                                {"reason": "a rash"}"""))
                .dispensed(any());

        assertThat(send(dispense(id, UUID.randomUUID())).getStatus()).isEqualTo(200);

        assertThat(second.get().join().getStatus()).isEqualTo(409);
        assertThat(prescriptions.findById(id))
                .get()
                .extracting(Prescription::getStatus)
                .isEqualTo(PrescriptionStatus.ACTIVE);
    }

    @Test
    void theLockOnlyWorksInsideATransactionSoItAsksForOne() {
        assertThatThrownBy(() -> patientLock.hold(patient)).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void prescriptionsForDifferentPatientsDoNotWaitForEachOther() {
        UUID someoneElse = UUID.randomUUID();
        transaction.executeWithoutResult(status -> {
            patientLock.hold(patient);
            CompletableFuture<Void> other = CompletableFuture.runAsync(
                    () -> transaction.executeWithoutResult(inner -> patientLock.hold(someoneElse)));
            assertThat(other).succeedsWithin(Duration.ofSeconds(10));
        });
    }

    /** The fact is the last thing that happens before the commit, so that is where the first request stops. */
    private PrescriptionFacts whenTheFirstOneIsSavedSend(MockHttpServletRequestBuilder request) {
        return doAnswer(fact -> {
                    fact.callRealMethod();
                    if (second.compareAndSet(null, new CompletableFuture<>())) {
                        second.set(CompletableFuture.supplyAsync(() -> send(request)));
                        await().atMost(Duration.ofSeconds(20))
                                .until(() -> second.get().isDone() || somebodyWaits());
                    }
                    return null;
                })
                .when(facts);
    }

    private boolean somebodyWaits() {
        return jdbc.sql("SELECT EXISTS (SELECT FROM pg_locks WHERE NOT granted)")
                .query(Boolean.class)
                .single();
    }

    private int timesDispensed(UUID id) {
        return prescriptions.findById(id).orElseThrow().getTimesDispensed();
    }

    /** With refills left, so that a second time would be possible. */
    private UUID saved() {
        return prescriptions.saveAndFlush(prescription(patient, WARFARIN, 3)).getId();
    }

    private MockHttpServletRequestBuilder issue(CodedConcept drug) {
        return issue(drug, "");
    }

    /** @param more further fields */
    private MockHttpServletRequestBuilder issue(CodedConcept drug, String more) {
        return as("PRACTITIONER", post("/api/v1/prescriptions"))
                .contentType("application/json")
                .content("""
                        {"encounterId": "%s", "code": "%s", "dosage": "1 a day", "quantity": 30,
                         "daysSupply": 30, "refills": 0%s}""".formatted(visit, drug.code(), more));
    }

    private static MockHttpServletRequestBuilder dispense(UUID id, UUID key) {
        return as("PHARMACIST", post("/api/v1/prescriptions/{id}/dispense", id))
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content("""
                        {"version": 0}""");
    }

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request) {
        try {
            return mockMvc.perform(request).andReturn().getResponse();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
