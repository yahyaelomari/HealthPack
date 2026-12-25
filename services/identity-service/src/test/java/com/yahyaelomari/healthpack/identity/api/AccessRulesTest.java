package com.yahyaelomari.healthpack.identity.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.common.security.KeycloakRealmRoleConverter;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.identity.config.SecurityConfig;
import com.yahyaelomari.healthpack.identity.service.ConsentService;
import com.yahyaelomari.healthpack.identity.service.LinkedIds;
import com.yahyaelomari.healthpack.identity.service.UserLinkService;
import jakarta.servlet.ServletException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
 * Who gets past the filter chain. The services are mocks and every login is linked to a patient, so any answer but a
 * 401 or 403 means the caller was let in. Whose consents a patient may see or change is ConsentApiTest.
 */
@WebMvcTest({IdentityController.class, ConsentController.class})
@Import(SecurityConfig.class)
class AccessRulesTest {

    private static final String ID = "11111111-1111-4111-8111-111111111111";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserLinkService userLinks;

    @MockitoBean
    private ConsentService consents;

    @MockitoBean
    private LinkedPatientLookup logins;

    @MockitoBean
    private PatientAccess patientAccess;

    @BeforeEach
    void everyLoginIsLinked() {
        when(userLinks.resolve(any())).thenReturn(new LinkedIds(UUID.fromString(ID), null));
        when(logins.patientOf(any())).thenReturn(Optional.of(UUID.fromString(ID)));
    }

    @ParameterizedTest(name = "{0} {1}: patient {2}, practitioner {3}, admin {4}, anyone else {5}")
    @CsvSource(textBlock = """
            GET,    /api/v1/identity/me,                     true, true, true, true
            GET,    /api/v1/identity/links?type=PATIENT&targetId={id}, false, false, true, false
            POST,   /api/v1/identity/links,                  false, false, true, false
            DELETE, /api/v1/identity/links/{id},             false, false, true, false
            GET,    /api/v1/consents?patientId={id},         true, true, true, false
            GET,    /api/v1/consents/history?patientId={id}, true, true, true, false
            PUT,    /api/v1/consents/AI_ASSISTANT,           true, false, false, false
            DELETE, /api/v1/consents/AI_ASSISTANT,           true, false, false, false
            POST,   /api/v1/consents,                        false, false, false, false
            DELETE, /api/v1/consents,                        false, false, false, false
            GET,    /api/v1/not-a-thing,                     false, false, false, false
            """)
    void eachRoleReachesOnlyItsOwnEndpoints(
            String method, String path, boolean patient, boolean practitioner, boolean admin, boolean anyoneElse)
            throws Exception {
        assertThat(letsIn(method, path, "PATIENT")).as("PATIENT").isEqualTo(patient);
        assertThat(letsIn(method, path, "PRACTITIONER")).as("PRACTITIONER").isEqualTo(practitioner);
        assertThat(letsIn(method, path, "ADMIN")).as("ADMIN").isEqualTo(admin);
        for (String role : List.of("PHARMACIST", "LAB", "SERVICE")) {
            assertThat(letsIn(method, path, role)).as(role).isEqualTo(anyoneElse);
        }
    }

    @Test
    void noTokenIsA401() throws Exception {
        mockMvc.perform(request(HttpMethod.GET, "/api/v1/consents?patientId=" + ID))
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
