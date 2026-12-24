package com.yahyaelomari.healthpack.pharmacy.api;

import static com.yahyaelomari.healthpack.pharmacy.support.TestData.NEVER_TOGETHER;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.NITROGLYCERIN;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.SILDENAFIL;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.WARFARIN;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.prescription;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.common.encounter.VisitLookup;
import com.yahyaelomari.healthpack.common.encounter.VisitNotFoundException;
import com.yahyaelomari.healthpack.common.encounter.VisitsUnavailableException;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import com.yahyaelomari.healthpack.common.security.IdentityUnavailableException;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.common.terminology.TerminologyUnavailableException;
import com.yahyaelomari.healthpack.common.terminology.UnknownCodeException;
import com.yahyaelomari.healthpack.pharmacy.domain.Interaction;
import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import com.yahyaelomari.healthpack.pharmacy.domain.Severity;
import com.yahyaelomari.healthpack.pharmacy.exception.InteractionsUnknownException;
import com.yahyaelomari.healthpack.pharmacy.grpc.InteractionClient;
import com.yahyaelomari.healthpack.pharmacy.repository.PrescriptionRepository;
import com.yahyaelomari.healthpack.pharmacy.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/** From the request to the database. clinical-service, terminology-service and identity-service are stand-ins. */
@SpringBootTest
@AutoConfigureMockMvc
class PrescriptionApiTest extends AbstractIntegrationTest {

    private static final String PRESCRIPTIONS = "/api/v1/prescriptions";
    private static final Interaction BLEEDING =
            new Interaction(Severity.MODERATE, "Bleeding is more likely.", "sildenafil", WARFARIN.code(), "warfarin");

    private static final Interaction NOR_WITH_WARFARIN =
            new Interaction(Severity.CONTRAINDICATED, "Invented.", "sildenafil", WARFARIN.code(), "warfarin");

    private final UUID visit = UUID.randomUUID();
    private final UUID patient = UUID.randomUUID();
    private final UUID practitioner = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PrescriptionRepository prescriptions;

    @MockitoBean
    private VisitLookup visits;

    @MockitoBean
    private CodeLookup codes;

    @MockitoBean
    private InteractionClient interactions;

    @MockitoBean
    private LinkedPatientLookup logins;

    @BeforeEach
    void anOpenVisit() {
        when(visits.requireOpen(visit))
                .thenReturn(EncounterSummary.newBuilder()
                        .setPatientId(patient.toString())
                        .setPractitionerId(practitioner.toString())
                        .build());
        for (CodedConcept drug : List.of(NITROGLYCERIN, SILDENAFIL, WARFARIN)) {
            when(codes.require(ConceptCategory.DRUG, drug.code())).thenReturn(drug);
        }
        when(logins.patientOf(any())).thenReturn(Optional.of(patient));
    }

    @AfterEach
    void leaveNothingBehind() {
        prescriptions.deleteAll();
    }

    @Test
    void aPrescriptionBelongsToThePatientOfTheVisit() throws Exception {
        String id = idOf(issue(WARFARIN)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString(PRESCRIPTIONS + "/")))
                .andExpect(jsonPath("$.warnings").isEmpty()));

        mockMvc.perform(as("PATIENT", get(PRESCRIPTIONS + "/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.encounterId").value(visit.toString()))
                .andExpect(jsonPath("$.patientId").value(patient.toString()))
                .andExpect(jsonPath("$.practitionerId").value(practitioner.toString()))
                .andExpect(jsonPath("$.code").value("855332"))
                .andExpect(jsonPath("$.display").value("warfarin sodium 5 MG Oral Tablet"))
                .andExpect(jsonPath("$.dosage").value("1 tablet each evening"))
                .andExpect(jsonPath("$.quantity").value(30))
                .andExpect(jsonPath("$.daysSupply").value(28))
                .andExpect(jsonPath("$.refills").value(2))
                .andExpect(jsonPath("$.refillsLeft").value(2))
                .andExpect(jsonPath("$.timesDispensed").value(0))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void aDangerousCombinationIsStoppedAndExplained() throws Exception {
        issue(NITROGLYCERIN);
        when(interactions.find(SILDENAFIL.code(), Set.of(NITROGLYCERIN.code()))).thenReturn(List.of(NEVER_TOGETHER));

        issue(SILDENAFIL)
                .andExpect(status().isUnprocessableContent())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.detail").value(containsString("overrideReason")))
                .andExpect(jsonPath("$.interactions.length()").value(1))
                .andExpect(jsonPath("$.interactions[0].severity").value("CONTRAINDICATED"))
                .andExpect(jsonPath("$.interactions[0].effect").value(containsString("Blood pressure")))
                .andExpect(jsonPath("$.interactions[0].drug.code").value(SILDENAFIL.code()))
                .andExpect(jsonPath("$.interactions[0].drug.display").value(SILDENAFIL.display()))
                .andExpect(jsonPath("$.interactions[0].drug.ingredient").value("sildenafil"))
                .andExpect(jsonPath("$.interactions[0].otherDrug.code").value(NITROGLYCERIN.code()))
                .andExpect(jsonPath("$.interactions[0].otherDrug.display").value(NITROGLYCERIN.display()))
                .andExpect(jsonPath("$.interactions[0].otherDrug.ingredient").value("nitroglycerin"));
        issue(SILDENAFIL, "  ").andExpect(status().isUnprocessableContent());

        assertThat(prescriptions.count()).isEqualTo(1);
    }

    @Test
    void aWrittenReasonAllowsItAndOnlyProfessionalsReadIt() throws Exception {
        issue(NITROGLYCERIN);
        when(interactions.find(SILDENAFIL.code(), Set.of(NITROGLYCERIN.code()))).thenReturn(List.of(NEVER_TOGETHER));

        String id = idOf(issue(SILDENAFIL, "stopped the other one last week", NITROGLYCERIN.code())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.overrideReason").value("stopped the other one last week"))
                .andExpect(jsonPath("$.warnings[0].severity").value("CONTRAINDICATED")));

        for (String professional : List.of("PRACTITIONER", "PHARMACIST")) {
            mockMvc.perform(as(professional, get(PRESCRIPTIONS + "/{id}", id)))
                    .andExpect(jsonPath("$.overrideReason").value("stopped the other one last week"));
            mockMvc.perform(as(professional, list()))
                    .andExpect(jsonPath("$.content[0].overrideReason").value("stopped the other one last week"));
        }
        mockMvc.perform(as("PATIENT", get(PRESCRIPTIONS + "/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overrideReason").isEmpty());
        mockMvc.perform(as("PATIENT", list()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id))
                .andExpect(jsonPath("$.content[0].overrideReason").isEmpty());
    }

    @Test
    void aReasonCoversOnlyTheDrugsThatItNames() throws Exception {
        issue(NITROGLYCERIN);
        issue(WARFARIN);
        when(interactions.find(SILDENAFIL.code(), Set.of(NITROGLYCERIN.code(), WARFARIN.code())))
                .thenReturn(List.of(NEVER_TOGETHER, NOR_WITH_WARFARIN));

        issue(SILDENAFIL, "a reason that is about no drug").andExpect(status().isUnprocessableContent());
        issue(SILDENAFIL, "warfarin was stopped", WARFARIN.code())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(containsString("overrideDrugs")))
                .andExpect(jsonPath("$.interactions[*].otherDrug.code")
                        .value(contains(NITROGLYCERIN.code(), WARFARIN.code())));
        issue(SILDENAFIL, "", NITROGLYCERIN.code(), WARFARIN.code()).andExpect(status().isUnprocessableContent());
        assertThat(prescriptions.count()).isEqualTo(2);

        issue(SILDENAFIL, "both were stopped", NITROGLYCERIN.code(), WARFARIN.code())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.overrideReason").value("both were stopped"));
    }

    @Test
    void whatTheReasonIsAboutHasToBeAListOfCodes() throws Exception {
        String[] tooMany = IntStream.range(0, 51).mapToObj(String::valueOf).toArray(String[]::new);

        issue(WARFARIN, "", tooMany).andExpect(status().isBadRequest());
        issue(WARFARIN, "", " ").andExpect(status().isBadRequest());
        issue(WARFARIN, "", (String) null).andExpect(status().isBadRequest());
        issue(WARFARIN, "", "1".repeat(33)).andExpect(status().isBadRequest());

        assertThat(prescriptions.count()).isZero();
    }

    @Test
    void lesserInteractionsAreAWarning() throws Exception {
        issue(WARFARIN);
        when(interactions.find(SILDENAFIL.code(), Set.of(WARFARIN.code()))).thenReturn(List.of(BLEEDING));

        issue(SILDENAFIL, "a reason that nothing asks for")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.warnings.length()").value(1))
                .andExpect(jsonPath("$.warnings[0].severity").value("MODERATE"))
                .andExpect(jsonPath("$.warnings[0].otherDrug.display").value(WARFARIN.display()))
                .andExpect(jsonPath("$.overrideReason").isEmpty());
    }

    @Test
    void onlyDrugsThatThePatientStillTakesAreChecked() throws Exception {
        cancel(idOf(issue(NITROGLYCERIN)), "a headache").andExpect(status().isOk());
        issue(WARFARIN);
        prescriptions.saveAndFlush(prescription(UUID.randomUUID(), NITROGLYCERIN, 0)); // someone else's

        issue(SILDENAFIL).andExpect(status().isCreated());

        verify(interactions).find(SILDENAFIL.code(), Set.of(WARFARIN.code()));
    }

    @Test
    void theSameDrugIsNotPrescribedTwiceWhileTheFirstOneIsActive() throws Exception {
        String first = idOf(issue(WARFARIN));

        issue(WARFARIN)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString(first)));

        cancel(first, "wrong strength").andExpect(status().isOk());
        issue(WARFARIN).andExpect(status().isCreated());
    }

    @ParameterizedTest
    @MethodSource
    void anUncheckedPrescriptionIsNotSaved(RuntimeException problem) throws Exception {
        when(interactions.find(any(), anyCollection())).thenThrow(problem);

        issue(WARFARIN).andExpect(status().isServiceUnavailable());

        assertThat(prescriptions.count()).isZero();
    }

    static Stream<RuntimeException> anUncheckedPrescriptionIsNotSaved() {
        return Stream.of(
                new TerminologyUnavailableException(new IllegalStateException("down")),
                new InteractionsUnknownException());
    }

    @Test
    void aPatientWhoseDrugsNeverStopChangingIsNotCheckedForever() throws Exception {
        when(interactions.find(eq(WARFARIN.code()), anyCollection())).thenAnswer(check -> {
            CodedConcept another = new CodedConcept(UUID.randomUUID().toString().substring(0, 8), "another", null);
            prescriptions.saveAndFlush(prescription(patient, another, 0));
            return List.of();
        });

        issue(WARFARIN)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("try again")));

        assertThat(prescriptions.findAll())
                .hasSize(3)
                .extracting(Prescription::getCode)
                .doesNotContain("855332");
    }

    @ParameterizedTest
    @MethodSource
    void nothingIsPrescribedWhenTheVisitDoesNotAllowIt(RuntimeException problem, int expected) throws Exception {
        when(visits.requireOpen(visit)).thenThrow(problem);

        issue(WARFARIN).andExpect(status().is(expected));

        assertThat(prescriptions.count()).isZero();
    }

    static Stream<Arguments> nothingIsPrescribedWhenTheVisitDoesNotAllowIt() {
        return Stream.of(
                Arguments.of(new VisitNotFoundException(UUID.randomUUID()), 404),
                Arguments.of(new StatusConflictException("closed"), 409),
                Arguments.of(new VisitsUnavailableException(new IllegalStateException("down")), 503));
    }

    @Test
    void aCodeThatIsNoDrugIsRefused() throws Exception {
        CodedConcept nobodyKnows = new CodedConcept("1", "", null);
        CodedConcept nobodyCanTell = new CodedConcept("2", "", null);
        when(codes.require(ConceptCategory.DRUG, "1"))
                .thenThrow(new UnknownCodeException(Set.of(ConceptCategory.DRUG), "1"));
        when(codes.require(ConceptCategory.DRUG, "2"))
                .thenThrow(new TerminologyUnavailableException(new IllegalStateException("down")));

        issue(nobodyKnows).andExpect(status().isBadRequest());
        issue(nobodyCanTell).andExpect(status().isServiceUnavailable());

        assertThat(prescriptions.count()).isZero();
    }

    @ParameterizedTest(name = "code {0}, dosage {1}, quantity {2}, for {3} days, refills {4}")
    @CsvSource({
        "' ',    1 a day, 30,   30,   2",
        "855332, ' ',     30,   30,   2",
        "855332, 1 a day, 0,    30,   2",
        "855332, 1 a day, 1001, 30,   2",
        "855332, 1 a day, 1.5,  30,   2",
        "855332, 1 a day, null, 30,   2",
        "855332, 1 a day, 30,   0,    2",
        "855332, 1 a day, 30,   366,  2",
        "855332, 1 a day, 30,   null, 2",
        "855332, 1 a day, 30,   30,   -1",
        "855332, 1 a day, 30,   30,   13",
        "855332, 1 a day, 30,   30,   null"
    })
    void anImpossiblePrescriptionIsRefused(
            String code, String dosage, String quantity, String daysSupply, String refills) throws Exception {
        String body = """
                {"encounterId": "%s", "code": "%s", "dosage": "%s", "quantity": %s, "daysSupply": %s, "refills": %s}""".formatted(visit, code, dosage, quantity, daysSupply, refills);

        mockMvc.perform(as("PRACTITIONER", post(PRESCRIPTIONS))
                        .contentType("application/json")
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aCancelledPrescriptionKeepsTheReasonAndStaysCancelled() throws Exception {
        String id = idOf(issue(WARFARIN));

        cancel(id, "a rash")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("a rash"))
                .andExpect(jsonPath("$.refillsLeft").value(0))
                .andExpect(jsonPath("$.version").value(1));
        cancel(id, "again").andExpect(status().isConflict());
        cancel(id, " ").andExpect(status().isBadRequest());
    }

    @Test
    void aPatientSeesOnlyTheirOwnPrescriptions() throws Exception {
        String id = idOf(issue(WARFARIN));
        when(logins.patientOf(any())).thenReturn(Optional.of(UUID.randomUUID()));

        mockMvc.perform(as("PATIENT", get(PRESCRIPTIONS + "/{id}", id))).andExpect(status().isNotFound());
        mockMvc.perform(as("PATIENT", get(PRESCRIPTIONS + "/{id}/dispenses", id)))
                .andExpect(status().isNotFound());
        mockMvc.perform(as("PATIENT", list())).andExpect(status().isForbidden());
    }

    @Test
    void withoutIdentityServiceNobodyKnowsWhoseRecordItIs() throws Exception {
        String id = idOf(issue(WARFARIN));
        when(logins.patientOf(any())).thenThrow(new IdentityUnavailableException(new IllegalStateException("down")));

        mockMvc.perform(as("PATIENT", get(PRESCRIPTIONS + "/{id}", id))).andExpect(status().isServiceUnavailable());
        mockMvc.perform(as("PHARMACIST", get(PRESCRIPTIONS + "/{id}", id))).andExpect(status().isOk());
    }

    @Test
    void theListIsNewestFirstAndCanBeFilteredByStatus() throws Exception {
        cancel(idOf(issue(NITROGLYCERIN)), "a headache");
        issue(WARFARIN);

        mockMvc.perform(as("PHARMACIST", list()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].code").value(contains(WARFARIN.code(), NITROGLYCERIN.code())));
        mockMvc.perform(as("PATIENT", list().param("status", "ACTIVE")))
                .andExpect(jsonPath("$.content[*].code").value(contains(WARFARIN.code())));
        mockMvc.perform(as("PATIENT", list().param("status", "COMPLETED,CANCELLED")))
                .andExpect(jsonPath("$.content[*].code").value(contains(NITROGLYCERIN.code())));
        mockMvc.perform(as("PATIENT", list().param("sort", "display")))
                .andExpect(jsonPath("$.content[*].code").value(contains(NITROGLYCERIN.code(), WARFARIN.code())));
    }

    /** Spring Data would accept the second and the third one, and the order would tell which one has a reason. */
    @ParameterizedTest
    @ValueSource(strings = {"nonsense", "overrideReason", "OverrideReason,desc"})
    void theListCannotBeSortedByWhatAPatientMustNotKnow(String sort) throws Exception {
        mockMvc.perform(as("PATIENT", list().param("sort", sort)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown sort field"));
    }

    @Test
    void aPrescriptionThatDoesNotExistIsNotFound() throws Exception {
        String nobody = UUID.randomUUID().toString();

        mockMvc.perform(as("PRACTITIONER", get(PRESCRIPTIONS + "/{id}", nobody)))
                .andExpect(status().isNotFound());
        mockMvc.perform(as("PRACTITIONER", get(PRESCRIPTIONS + "/{id}/dispenses", nobody)))
                .andExpect(status().isNotFound());
        cancel(nobody, "typo").andExpect(status().isNotFound());
    }

    private ResultActions issue(CodedConcept drug) throws Exception {
        return issue(drug, "");
    }

    /** @param overrideDrugs what the reason is about */
    private ResultActions issue(CodedConcept drug, String overrideReason, String... overrideDrugs) throws Exception {
        return mockMvc.perform(as("PRACTITIONER", post(PRESCRIPTIONS))
                .contentType("application/json")
                .content("""
                        {"encounterId": "%s", "code": "%s", "dosage": "1 tablet each evening", "quantity": 30,
                         "daysSupply": 28, "refills": 2, "overrideReason": "%s", "overrideDrugs": %s}""".formatted(
                        visit,
                        drug.code(),
                        overrideReason,
                        JsonMapper.shared().writeValueAsString(overrideDrugs))));
    }

    private ResultActions cancel(String id, String reason) throws Exception {
        return mockMvc.perform(as("PRACTITIONER", post(PRESCRIPTIONS + "/{id}/cancel", id))
                .contentType("application/json")
                .content("""
                        {"reason": "%s"}""".formatted(reason)));
    }

    private MockHttpServletRequestBuilder list() {
        return get(PRESCRIPTIONS).param("patientId", patient.toString());
    }

    private static String idOf(ResultActions issued) throws Exception {
        return JsonPath.read(issued.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}
