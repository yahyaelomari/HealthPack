package com.yahyaelomari.healthpack.notification.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.notification.config.SecurityConfig;
import com.yahyaelomari.healthpack.notification.service.NotificationQueryService;
import com.yahyaelomari.healthpack.notification.service.PreferenceService;
import com.yahyaelomari.healthpack.notification.service.PushSubscriptionService;
import java.util.Optional;
import java.util.UUID;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Every endpoint, and who may call it. A patient here asks for their own record. */
@WebMvcTest({PreferenceController.class, NotificationController.class, PushSubscriptionController.class})
@Import({SecurityConfig.class, PatientAccess.class})
class AccessRulesTest {

    private static final UUID ME = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LinkedPatientLookup lookup;

    @MockitoBean
    private PreferenceService preferenceService;

    @MockitoBean
    private PushSubscriptionService pushSubscriptionService;

    @MockitoBean
    private NotificationQueryService notificationQueryService;

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
        // method, path,                                  PATIENT, PRACTITIONER, ADMIN
        "GET, /api/v1/notifications/preferences/{id},     true,    false,        true",
        "PUT, /api/v1/notifications/preferences/{id},     true,    false,        true",
        "GET, /api/v1/push-subscriptions/key,             true,    false,        false",
        "POST, /api/v1/push-subscriptions,                true,    false,        false",
        "DELETE, /api/v1/push-subscriptions/{id},         true,    false,        false",
        "GET, /api/v1/notifications,                      false,   false,        true",
        "GET, /api/v1/notifications/without-a-rule,       false,   false,        false",
    })
    void onlyTheseRolesGetIn(String method, String path, boolean patient, boolean practitioner, boolean admin) {
        when(lookup.patientOf(any())).thenReturn(Optional.of(ME));

        SoftAssertions.assertSoftly(softly -> {
            softly.assertThat(letsIn(method, path, "PATIENT")).as("PATIENT").isEqualTo(patient);
            softly.assertThat(letsIn(method, path, "PRACTITIONER"))
                    .as("PRACTITIONER")
                    .isEqualTo(practitioner);
            softly.assertThat(letsIn(method, path, "ADMIN")).as("ADMIN").isEqualTo(admin);
            // 401, or 403 for a write: Spring's CSRF check comes first
            softly.assertThat(status(call(method, path))).as("no token").isIn(401, 403);
        });
    }

    @Test
    void aPatientCannotOpenSomeoneElsesPreferences() {
        when(lookup.patientOf(any())).thenReturn(Optional.of(UUID.randomUUID()));

        SoftAssertions.assertSoftly(softly -> {
            for (String method : new String[] {"GET", "PUT"}) {
                softly.assertThat(letsIn(method, "/api/v1/notifications/preferences/{id}", "PATIENT"))
                        .as(method)
                        .isFalse();
            }
        });
    }

    private boolean letsIn(String method, String path, String role) {
        return status(call(method, path).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_" + role)))) != 403;
    }

    private static MockHttpServletRequestBuilder call(String method, String path) {
        MockHttpServletRequestBuilder request = path.contains("{id}")
                ? request(HttpMethod.valueOf(method), path, ME)
                : request(HttpMethod.valueOf(method), path);
        return request.contentType(MediaType.APPLICATION_JSON)
                .content(
                        path.contains("push")
                                ? PushSubscriptionControllerTest.subscriptionOf(ME)
                                : "{\"emailEnabled\":true,\"smsEnabled\":false,\"timeZone\":\"Europe/Paris\"}");
    }

    private int status(MockHttpServletRequestBuilder request) {
        try {
            return mockMvc.perform(request).andReturn().getResponse().getStatus();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
