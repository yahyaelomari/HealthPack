package com.yahyaelomari.healthpack.clinical.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.clinical.config.SecurityConfig;
import com.yahyaelomari.healthpack.clinical.service.ConditionService;
import com.yahyaelomari.healthpack.clinical.service.EncounterService;
import com.yahyaelomari.healthpack.clinical.service.ObservationService;
import com.yahyaelomari.healthpack.clinical.service.TimelineService;
import com.yahyaelomari.healthpack.common.security.KeycloakRealmRoleConverter;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import jakarta.servlet.ServletException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Who gets past the filter chain. The services are mocks, so any answer but a 401 or 403 means the
 * caller was let in, a controller tripping over a mock's null included. Whose records a patient may
 * open is OwnRecordsTest.
 */
@WebMvcTest({
    EncounterController.class,
    ObservationController.class,
    ConditionController.class,
    TimelineController.class
})
@Import(SecurityConfig.class)
class AccessRulesTest {

    private static final String ID = "11111111-1111-4111-8111-111111111111";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EncounterService encounterService;

    @MockitoBean
    private ObservationService observationService;

    @MockitoBean
    private ConditionService conditionService;

    @MockitoBean
    private TimelineService timelineService;

    @MockitoBean
    private PatientAccess patientAccess;

    @MockitoBean
    private EncounterAccess encounterAccess;

    @ParameterizedTest(name = "{0} {1}: patient {2}, practitioner {3}, admin {4}")
    @CsvSource(textBlock = """
            GET,  /api/v1/encounters/{id},              true, true, false
            GET,  /api/v1/encounters?patientId={id},    true, true, false
            POST, /api/v1/encounters,                   false, true, false
            POST, /api/v1/encounters/{id}/finish,       false, true, false
            POST, /api/v1/encounters/{id}/cancel,       false, true, false
            GET,  /api/v1/encounters/{id}/observations, true, true, false
            POST, /api/v1/encounters/{id}/observations, false, true, false
            GET,  /api/v1/encounters/{id}/conditions,   true, true, false
            POST, /api/v1/encounters/{id}/conditions,   false, true, false
            POST, /api/v1/conditions/{id}/resolve,      false, true, false
            GET,  /api/v1/timeline?patientId={id},      true, true, false
            POST, /api/v1/timeline,                     false, false, false
            """)
    void eachRoleReachesOnlyItsOwnEndpoints(
            String method, String path, boolean patient, boolean practitioner, boolean admin) throws Exception {
        assertThat(letsIn(method, path, "PATIENT")).as("PATIENT").isEqualTo(patient);
        assertThat(letsIn(method, path, "PRACTITIONER")).as("PRACTITIONER").isEqualTo(practitioner);
        assertThat(letsIn(method, path, "ADMIN")).as("ADMIN").isEqualTo(admin);
    }

    @Test
    void aPathWithoutARuleIsRefusedEvenToStaff() throws Exception {
        assertThat(letsIn("GET", "/api/v1/not-a-thing", "PRACTITIONER")).isFalse();
        assertThat(letsIn("GET", "/api/v1/not-a-thing", "ADMIN")).isFalse();
    }

    @Test
    void noTokenIsA401() throws Exception {
        mockMvc.perform(request(HttpMethod.GET, "/api/v1/encounters/{id}".replace("{id}", ID)))
                .andExpect(status().isUnauthorized());
    }

    // The role travels as Keycloak sends it, so the converter from healthpack-common is part of what is tested.
    private boolean letsIn(String method, String path, String role) throws Exception {
        try {
            int status = mockMvc.perform(request(HttpMethod.valueOf(method), path.replace("{id}", ID))
                            .with(jwt().jwt(token -> token.claim("realm_access", Map.of("roles", List.of(role))))
                                    .authorities(new KeycloakRealmRoleConverter())))
                    .andReturn()
                    .getResponse()
                    .getStatus();
            return status != 401 && status != 403;
        } catch (ServletException reachedTheController) {
            return true;
        }
    }
}
