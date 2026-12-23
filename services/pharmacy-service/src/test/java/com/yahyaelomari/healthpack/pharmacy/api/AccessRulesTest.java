package com.yahyaelomari.healthpack.pharmacy.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.common.security.KeycloakRealmRoleConverter;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.pharmacy.config.SecurityConfig;
import com.yahyaelomari.healthpack.pharmacy.service.DispenseService;
import com.yahyaelomari.healthpack.pharmacy.service.PrescriptionService;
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
 * Who gets past the filter chain. The services are mocks, so any answer but a 401 or 403 means the caller was let in.
 * Whose prescriptions a patient may open is PrescriptionApiTest.
 */
@WebMvcTest(PrescriptionController.class)
@Import(SecurityConfig.class)
class AccessRulesTest {

    private static final String ID = "11111111-1111-4111-8111-111111111111";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PrescriptionService prescriptions;

    @MockitoBean
    private DispenseService dispenses;

    @MockitoBean
    private PatientAccess patientAccess;

    @ParameterizedTest(name = "{0} {1}: patient {2}, practitioner {3}, pharmacist {4}")
    @CsvSource(textBlock = """
            GET,  /api/v1/prescriptions/{id},           true,  true,  true
            GET,  /api/v1/prescriptions/{id}/dispenses, true,  true,  true
            GET,  /api/v1/prescriptions?patientId={id}, true,  true,  true
            POST, /api/v1/prescriptions,                false, true,  false
            POST, /api/v1/prescriptions/{id}/cancel,    false, true,  false
            POST, /api/v1/prescriptions/{id}/dispense,  false, false, true
            GET,  /api/v1/not-a-thing,                  false, false, false
            """)
    void eachRoleReachesOnlyItsOwnEndpoints(
            String method, String path, boolean patient, boolean practitioner, boolean pharmacist) throws Exception {
        assertThat(letsIn(method, path, "PATIENT")).as("PATIENT").isEqualTo(patient);
        assertThat(letsIn(method, path, "PRACTITIONER")).as("PRACTITIONER").isEqualTo(practitioner);
        assertThat(letsIn(method, path, "PHARMACIST")).as("PHARMACIST").isEqualTo(pharmacist);
        // Nobody here has anything to do with them
        assertThat(letsIn(method, path, "ADMIN")).as("ADMIN").isFalse();
        assertThat(letsIn(method, path, "LAB")).as("LAB").isFalse();
        assertThat(letsIn(method, path, "SERVICE")).as("SERVICE").isFalse();
    }

    @Test
    void noTokenIsA401() throws Exception {
        mockMvc.perform(request(HttpMethod.GET, "/api/v1/prescriptions/" + ID)).andExpect(status().isUnauthorized());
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
