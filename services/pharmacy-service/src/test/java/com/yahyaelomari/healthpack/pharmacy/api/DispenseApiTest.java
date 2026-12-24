package com.yahyaelomari.healthpack.pharmacy.api;

import static com.yahyaelomari.healthpack.pharmacy.support.TestData.WARFARIN;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.prescription;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import com.yahyaelomari.healthpack.pharmacy.domain.PrescriptionStatus;
import com.yahyaelomari.healthpack.pharmacy.repository.DispenseRepository;
import com.yahyaelomari.healthpack.pharmacy.repository.PrescriptionRepository;
import com.yahyaelomari.healthpack.pharmacy.support.AbstractIntegrationTest;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** A pharmacist hands a prescription out. */
@SpringBootTest
@AutoConfigureMockMvc
class DispenseApiTest extends AbstractIntegrationTest {

    private static final String DISPENSE = "/api/v1/prescriptions/{id}/dispense";

    private static final String VERSION_0 = "{\"version\": 0}";

    private final UUID patient = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PrescriptionRepository prescriptions;

    @Autowired
    private DispenseRepository dispenses;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private LinkedPatientLookup logins;

    @AfterEach
    void leaveNothingBehind() {
        dispenses.deleteAll();
        prescriptions.deleteAll();
    }

    @Test
    void eachTimeAfterTheFirstUsesARefill() throws Exception {
        UUID id = saved(1);

        dispense(id, UUID.randomUUID(), 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.prescriptionId").value(id.toString()))
                .andExpect(jsonPath("$.number").value(1))
                .andExpect(jsonPath("$.quantity").value(30));
        assertThat(prescriptions.findById(id)).get().satisfies(prescription -> {
            assertThat(prescription.getRefillsLeft()).isEqualTo(1);
            assertThat(prescription.getStatus()).isEqualTo(PrescriptionStatus.ACTIVE);
        });

        dispense(id, UUID.randomUUID(), 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(2));
        assertThat(prescriptions.findById(id))
                .get()
                .extracting(Prescription::getStatus)
                .isEqualTo(PrescriptionStatus.COMPLETED);

        dispense(id, UUID.randomUUID(), 2)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("COMPLETED")));
        assertThat(dispenses.count()).isEqualTo(2);
    }

    @Test
    void aRepeatedRequestGetsTheFirstAnswerAndHandsOutNothing() throws Exception {
        UUID id = saved(3);
        UUID key = UUID.randomUUID();

        String first = bodyOf(dispense(id, key, 0).andExpect(status().isOk()));

        // By now the prescription has version 1, and the repeat still says 0
        assertThat(prescriptions.findById(id))
                .get()
                .extracting(Prescription::getVersion)
                .isEqualTo(1L);
        assertThat(bodyOf(dispense(id, key, 0).andExpect(status().isOk()))).isEqualTo(first);
        assertThat(prescriptions.findById(id))
                .get()
                .extracting(Prescription::getTimesDispensed)
                .isEqualTo(1);
        assertThat(dispenses.count()).isEqualTo(1);
        assertThat(factsAbout(id)).isEqualTo(1);
    }

    @Test
    void theFirstAnswerIsStillThereWhenThePrescriptionIsOver() throws Exception {
        UUID completed = saved(0);
        UUID key = UUID.randomUUID();
        String first = bodyOf(dispense(completed, key, 0));

        assertThat(bodyOf(dispense(completed, key, 0).andExpect(status().isOk())))
                .isEqualTo(first);
    }

    @Test
    void aKeyIsNotUsedForSomethingElse() throws Exception {
        UUID id = saved(3);
        UUID key = UUID.randomUUID();
        dispense(id, key, 0, 10).andExpect(status().isOk());

        dispense(id, key, 0, 10).andExpect(status().isOk());
        dispense(id, key, 0, 20)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Idempotency-Key")));

        assertThat(dispenses.count()).isEqualTo(1);
    }

    @Test
    void lessThanPrescribedCanBeHandedOutButNotMore() throws Exception {
        UUID id = saved(3);

        dispense(id, UUID.randomUUID(), 0, 31).andExpect(status().isBadRequest());
        dispense(id, UUID.randomUUID(), 0, 0).andExpect(status().isBadRequest());
        assertThat(dispenses.count()).isZero();

        dispense(id, UUID.randomUUID(), 0, 10)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity").value(10));
    }

    @Test
    void aCancelledPrescriptionIsNotHandedOut() throws Exception {
        Prescription cancelled = prescription(patient, WARFARIN, 3);
        cancelled.cancel("a rash");
        UUID id = prescriptions.saveAndFlush(cancelled).getId();

        dispense(id, UUID.randomUUID(), 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("CANCELLED")));

        assertThat(dispenses.count()).isZero();
    }

    @Test
    void aPrescriptionThatDoesNotExistIsNotFound() throws Exception {
        dispense(UUID.randomUUID(), UUID.randomUUID(), 0).andExpect(status().isNotFound());
    }

    /** Two pharmacists opened the same prescription, and the second one didn't see that the first one was faster. */
    @Test
    void whoeverLooksAtAnOldPrescriptionHandsOutNothing() throws Exception {
        UUID id = saved(3);
        dispense(id, UUID.randomUUID(), 0).andExpect(status().isOk());

        dispense(id, UUID.randomUUID(), 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("has changed since it was opened")));

        assertThat(prescriptions.findById(id))
                .get()
                .extracting(Prescription::getRefillsLeft)
                .isEqualTo(3);
        assertThat(dispenses.count()).isEqualTo(1);
        assertThat(factsAbout(id)).isEqualTo(1);

        // After another look it is the next refill, on purpose
        dispense(id, UUID.randomUUID(), 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.number").value(2));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"", "{}", "{\"quantity\": 10}", "{\"version\": null}", "{\"version\": -1}", "{\"version\": 0.5}"
            })
    void withoutAVersionNothingIsHandedOut(String body) throws Exception {
        mockMvc.perform(as("PHARMACIST", post(DISPENSE, saved(3)))
                        .header("Idempotency-Key", UUID.randomUUID())
                        .contentType("application/json")
                        .content(body))
                .andExpect(status().isBadRequest());

        assertThat(dispenses.count()).isZero();
    }

    @Test
    void withoutAKeyNothingIsHandedOut() throws Exception {
        mockMvc.perform(as("PHARMACIST", post(DISPENSE, saved(3)))
                        .contentType("application/json")
                        .content(VERSION_0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("Idempotency-Key")));

        assertThat(dispenses.count()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "click-1"})
    void aKeyIsAUuid(String key) throws Exception {
        mockMvc.perform(as("PHARMACIST", post(DISPENSE, saved(3)))
                        .header("Idempotency-Key", key)
                        .contentType("application/json")
                        .content(VERSION_0))
                .andExpect(status().isBadRequest());

        assertThat(dispenses.count()).isZero();
    }

    @Test
    void thePatientSeesWhenItWasHandedOut() throws Exception {
        UUID id = saved(3);
        when(logins.patientOf(any())).thenReturn(Optional.of(patient));
        MockHttpServletRequestBuilder history = get("/api/v1/prescriptions/{id}/dispenses", id);
        mockMvc.perform(as("PATIENT", history))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        dispense(id, UUID.randomUUID(), 0, 10);
        dispense(id, UUID.randomUUID(), 1);

        mockMvc.perform(as("PATIENT", history))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].number").value(contains(1, 2)))
                .andExpect(jsonPath("$[*].quantity").value(contains(10, 30)));
    }

    private UUID saved(int refills) {
        return prescriptions
                .saveAndFlush(prescription(patient, WARFARIN, refills))
                .getId();
    }

    private ResultActions dispense(UUID id, UUID key, long version) throws Exception {
        return dispense(id, key, version, null);
    }

    private ResultActions dispense(UUID id, UUID key, long version, Integer quantity) throws Exception {
        return mockMvc.perform(as("PHARMACIST", post(DISPENSE, id))
                .header("Idempotency-Key", key)
                .contentType("application/json")
                .content("""
                        {"version": %d, "quantity": %d}""".formatted(version, quantity)));
    }

    /** They wait in the outbox, because nothing publishes them in this test. */
    private long factsAbout(UUID id) {
        return jdbc.sql("SELECT count(*) FROM outbox_event WHERE subject = :id")
                .param("id", id)
                .query(Long.class)
                .single();
    }

    private static String bodyOf(ResultActions answer) throws Exception {
        return answer.andReturn().getResponse().getContentAsString();
    }

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}
