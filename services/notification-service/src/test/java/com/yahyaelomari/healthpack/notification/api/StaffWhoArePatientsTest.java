package com.yahyaelomari.healthpack.notification.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.notification.config.SecurityConfig;
import com.yahyaelomari.healthpack.notification.service.PreferenceService;
import com.yahyaelomari.healthpack.notification.service.PushSubscriptionService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Someone who works here can be a patient too, with the same login. The rule for the endpoint lets them in as a patient,
 * and then their other role must not open everyone's records.
 */
@WebMvcTest({PreferenceController.class, PushSubscriptionController.class})
@Import({SecurityConfig.class, PatientAccess.class})
class StaffWhoArePatientsTest {

    private static final UUID OWN = UUID.randomUUID();
    private static final UUID SOMEONE_ELSE = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LinkedPatientLookup logins;

    @MockitoBean
    private PreferenceService preferences;

    @MockitoBean
    private PushSubscriptionService subscriptions;

    @BeforeEach
    void theirLoginIsLinkedToTheirOwnRecord() {
        when(logins.patientOf(any())).thenReturn(Optional.of(OWN));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PRACTITIONER", "PHARMACIST", "LAB"})
    void theirWorkOpensNothingHere(String role) throws Exception {
        assertThat(status("/api/v1/notifications/preferences/{id}", OWN, role)).isEqualTo(200);
        assertThat(status("/api/v1/notifications/preferences/{id}", SOMEONE_ELSE, role))
                .isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN"})
    void theirWorkStillCountsWhereItShould(String role) throws Exception {
        assertThat(status("/api/v1/notifications/preferences/{id}", SOMEONE_ELSE, role))
                .isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "PRACTITIONER"})
    void nobodyGetsSomeoneElsesMessagesOnTheirOwnBrowser(String role) throws Exception {
        MockHttpServletRequestBuilder subscribe = post("/api/v1/push-subscriptions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(PushSubscriptionControllerTest.subscriptionOf(SOMEONE_ELSE));

        assertThat(status(subscribe, role)).isEqualTo(403);
        verifyNoInteractions(subscriptions);
    }

    private int status(String path, UUID id, String role) throws Exception {
        return status(get(path, id), role);
    }

    private int status(MockHttpServletRequestBuilder request, String role) throws Exception {
        return mockMvc.perform(request.with(jwt().authorities(
                                new SimpleGrantedAuthority("ROLE_PATIENT"),
                                new SimpleGrantedAuthority("ROLE_" + role))))
                .andReturn()
                .getResponse()
                .getStatus();
    }
}
