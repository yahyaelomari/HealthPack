package com.yahyaelomari.healthpack.identity.api;

import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.common.security.KeycloakRealmRoleConverter;
import com.yahyaelomari.healthpack.identity.api.dto.UserLinkResponse;
import com.yahyaelomari.healthpack.identity.config.SecurityConfig;
import com.yahyaelomari.healthpack.identity.domain.LinkType;
import com.yahyaelomari.healthpack.identity.exception.AlreadyLinkedException;
import com.yahyaelomari.healthpack.identity.exception.PatientNotFoundException;
import com.yahyaelomari.healthpack.identity.exception.PatientServiceUnavailableException;
import com.yahyaelomari.healthpack.identity.exception.UserLinkNotFoundException;
import com.yahyaelomari.healthpack.identity.service.LinkedIds;
import com.yahyaelomari.healthpack.identity.service.UserLinkService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(IdentityController.class)
@Import(SecurityConfig.class)
class IdentityControllerTest {

    private static final UUID PATIENT_ID = UUID.randomUUID();
    private static final String LINK_BODY = """
            { "subject": "sub-1", "type": "PATIENT", "targetId": "%s" }
            """.formatted(PATIENT_ID);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserLinkService userLinkService;

    @Test
    void meReturnsTheCallersRolesAndPatient() throws Exception {
        when(userLinkService.resolve("sub-1")).thenReturn(new LinkedIds(PATIENT_ID, null));

        mockMvc.perform(get("/api/v1/identity/me").with(as("PATIENT", "offline_access")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("sub-1"))
                .andExpect(jsonPath("$.username").value("pat.jones"))
                .andExpect(jsonPath("$.roles.length()").value(1))
                .andExpect(jsonPath("$.roles[0]").value("PATIENT"))
                .andExpect(jsonPath("$.patientId").value(PATIENT_ID.toString()))
                .andExpect(jsonPath("$.practitionerId").isEmpty());
    }

    @Test
    void meKnowsEveryRoleOfAPerson() throws Exception {
        when(userLinkService.resolve("sub-1")).thenReturn(new LinkedIds(null, null));

        mockMvc.perform(get("/api/v1/identity/me")
                        .with(as("PATIENT", "PRACTITIONER", "PHARMACIST", "ADMIN", "SERVICE", "offline_access")))
                .andExpect(jsonPath("$.roles").value(contains("ADMIN", "PATIENT", "PHARMACIST", "PRACTITIONER")));
    }

    @Test
    void meWithoutATokenIsA401() throws Exception {
        mockMvc.perform(get("/api/v1/identity/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void anAdminLinksALogin() throws Exception {
        when(userLinkService.link(any()))
                .thenReturn(new UserLinkResponse(
                        UUID.randomUUID(),
                        "sub-1",
                        LinkType.PATIENT,
                        PATIENT_ID,
                        Instant.parse("2026-01-01T00:00:00Z")));

        mockMvc.perform(post("/api/v1/identity/links")
                        .with(as("ADMIN"))
                        .contentType("application/json")
                        .content(LINK_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.targetId").value(PATIENT_ID.toString()));
    }

    @Test
    void anAdminFindsTheLoginOfARecord() throws Exception {
        UUID withoutLogin = UUID.randomUUID();
        UserLinkResponse link =
                new UserLinkResponse(UUID.randomUUID(), "sub-1", LinkType.PATIENT, PATIENT_ID, Instant.EPOCH);
        when(userLinkService.findLinkOf(LinkType.PATIENT, PATIENT_ID)).thenReturn(Optional.of(link));
        when(userLinkService.findLinkOf(LinkType.PATIENT, withoutLogin)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/identity/links?type=PATIENT&targetId={id}", PATIENT_ID)
                        .with(as("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(link.id().toString()));
        mockMvc.perform(get("/api/v1/identity/links?type=PATIENT&targetId={id}", withoutLogin)
                        .with(as("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void aLinkIsOnlyLookedUpForAKnownKindOfRecord() throws Exception {
        mockMvc.perform(get("/api/v1/identity/links?type=PHARMACY&targetId={id}", PATIENT_ID)
                        .with(as("ADMIN")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(userLinkService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "PRACTITIONER"})
    void nobodyElseCanLinkOrUnlink(String role) throws Exception {
        mockMvc.perform(post("/api/v1/identity/links")
                        .with(as(role))
                        .contentType("application/json")
                        .content(LINK_BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/identity/links/{id}", UUID.randomUUID()).with(as(role)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(userLinkService);
    }

    @Test
    void aMissingSubjectIsA400ThatNamesTheField() throws Exception {
        mockMvc.perform(post("/api/v1/identity/links")
                        .with(as("ADMIN"))
                        .contentType("application/json")
                        .content(LINK_BODY.replace("sub-1", " ")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value("subject: must not be blank"));
    }

    @Test
    void failuresKeepTheirStatus() throws Exception {
        expectLinkFailure(new AlreadyLinkedException(null), 409);
        expectLinkFailure(new PatientNotFoundException(PATIENT_ID), 404);
        expectLinkFailure(new PatientServiceUnavailableException(null), 503);
    }

    @Test
    void unlinkReturns204OrA404() throws Exception {
        UUID known = UUID.randomUUID();
        UUID unknown = UUID.randomUUID();
        doThrow(new UserLinkNotFoundException(unknown)).when(userLinkService).unlink(unknown);

        mockMvc.perform(delete("/api/v1/identity/links/{id}", known).with(as("ADMIN")))
                .andExpect(status().isNoContent());
        verify(userLinkService).unlink(known);
        mockMvc.perform(delete("/api/v1/identity/links/{id}", unknown).with(as("ADMIN")))
                .andExpect(status().isNotFound());
    }

    private void expectLinkFailure(RuntimeException failure, int status) throws Exception {
        doThrow(failure).when(userLinkService).link(any());
        mockMvc.perform(post("/api/v1/identity/links")
                        .with(as("ADMIN"))
                        .contentType("application/json")
                        .content(LINK_BODY))
                .andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    private static RequestPostProcessor as(String... roles) {
        return jwt().jwt(token -> token.subject("sub-1")
                        .claim("preferred_username", "pat.jones")
                        .claim("realm_access", Map.of("roles", List.of(roles))))
                .authorities(new KeycloakRealmRoleConverter());
    }
}
