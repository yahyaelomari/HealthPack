package com.yahyaelomari.healthpack.ai.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.ai.config.SecurityConfig;
import com.yahyaelomari.healthpack.ai.service.QuestionHistory;
import com.yahyaelomari.healthpack.common.security.KeycloakRealmRoleConverter;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Who gets past the filter chain. Every login here belongs to the patient that is asked for. */
@WebMvcTest(QuestionController.class)
@Import(SecurityConfig.class)
class AccessRulesTest {

    private static final String ID = "11111111-1111-4111-8111-111111111111";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private QuestionHistory questions;

    @MockitoBean
    private LinkedPatientLookup linkedPatients;

    @BeforeEach
    void everyLoginIsLinked() {
        Mockito.when(linkedPatients.patientOf(ArgumentMatchers.any())).thenReturn(Optional.of(UUID.fromString(ID)));
    }

    @ParameterizedTest(name = "{0} {1}: patient {2}, practitioner {3}, admin {4}")
    @CsvSource(textBlock = """
            GET,    /api/v1/ai/questions?patientId={id}, true,  false, false
            DELETE, /api/v1/ai/questions?patientId={id}, false, false, false
            POST,   /api/v1/ai/questions,                false, false, false
            GET,    /api/v1/ai/questions/{id},           false, false, false
            GET,    /api/v1/not-a-thing,                 false, false, false
            """)
    void eachRoleReachesOnlyItsOwnEndpoints(
            String method, String path, boolean patient, boolean practitioner, boolean admin) throws Exception {
        assertThat(letsIn(method, path, "PATIENT")).as("PATIENT").isEqualTo(patient);
        assertThat(letsIn(method, path, "PRACTITIONER")).as("PRACTITIONER").isEqualTo(practitioner);
        assertThat(letsIn(method, path, "ADMIN")).as("ADMIN").isEqualTo(admin);
        assertThat(letsIn(method, path, "SERVICE")).as("SERVICE").isFalse();
    }

    @Test
    void noTokenIsA401() throws Exception {
        mockMvc.perform(request(HttpMethod.GET, "/api/v1/ai/questions?patientId=" + ID))
                .andExpect(status().isUnauthorized());
    }

    // The role travels as Keycloak sends it, so the converter from healthpack-common is part of what is tested.
    private boolean letsIn(String method, String path, String role) throws Exception {
        int status = mockMvc.perform(request(HttpMethod.valueOf(method), path.replace("{id}", ID))
                        .with(jwt().jwt(token -> token.claim("realm_access", Map.of("roles", List.of(role))))
                                .authorities(new KeycloakRealmRoleConverter())))
                .andReturn()
                .getResponse()
                .getStatus();
        return status != 401 && status != 403;
    }
}
