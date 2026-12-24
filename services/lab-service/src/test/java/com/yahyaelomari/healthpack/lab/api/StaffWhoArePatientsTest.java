package com.yahyaelomari.healthpack.lab.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.lab.api.dto.LabOrderResponse;
import com.yahyaelomari.healthpack.lab.config.SecurityConfig;
import com.yahyaelomari.healthpack.lab.service.LabOrderService;
import com.yahyaelomari.healthpack.lab.service.LabReportService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Someone who works here can be a patient too, with the same login. The rule for the endpoint lets them in as a patient,
 * and then their other role must not open everyone's records.
 */
@WebMvcTest({LabOrderController.class, LabResultController.class})
@Import({SecurityConfig.class, PatientAccess.class})
class StaffWhoArePatientsTest {

    private static final UUID OWN = UUID.randomUUID();
    private static final UUID SOMEONE_ELSE = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LinkedPatientLookup logins;

    @MockitoBean
    private LabOrderService orders;

    @MockitoBean
    private LabReportService reports;

    @BeforeEach
    void theirLoginIsLinkedToTheirOwnRecord() {
        when(logins.patientOf(any())).thenReturn(Optional.of(OWN));
        LabOrderResponse theirs = mock(LabOrderResponse.class);
        when(theirs.patientId()).thenReturn(SOMEONE_ELSE);
        when(orders.findById(any())).thenReturn(theirs);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "PHARMACIST", "LAB"})
    void theirWorkOpensNothingHere(String role) throws Exception {
        assertThat(status("/api/v1/lab-orders?patientId={id}", OWN, role)).isEqualTo(200);
        assertThat(status("/api/v1/lab-orders?patientId={id}", SOMEONE_ELSE, role))
                .isEqualTo(403);
        assertThat(status("/api/v1/lab-results?patientId={id}", OWN, role)).isEqualTo(200);
        assertThat(status("/api/v1/lab-results?patientId={id}", SOMEONE_ELSE, role))
                .isEqualTo(403);
        assertThat(status("/api/v1/lab-orders/{id}", UUID.randomUUID(), role)).isEqualTo(404);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PRACTITIONER"})
    void theirWorkStillCountsWhereItShould(String role) throws Exception {
        assertThat(status("/api/v1/lab-orders?patientId={id}", SOMEONE_ELSE, role))
                .isEqualTo(200);
        assertThat(status("/api/v1/lab-results?patientId={id}", SOMEONE_ELSE, role))
                .isEqualTo(200);
        assertThat(status("/api/v1/lab-orders/{id}", SOMEONE_ELSE, role)).isEqualTo(200);
    }

    private int status(String path, UUID id, String role) throws Exception {
        return mockMvc.perform(get(path, id)
                        .with(jwt().authorities(
                                        new SimpleGrantedAuthority("ROLE_PATIENT"),
                                        new SimpleGrantedAuthority("ROLE_" + role))))
                .andReturn()
                .getResponse()
                .getStatus();
    }
}
