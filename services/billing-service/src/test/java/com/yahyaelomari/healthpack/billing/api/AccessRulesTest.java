package com.yahyaelomari.healthpack.billing.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.billing.config.SecurityConfig;
import com.yahyaelomari.healthpack.billing.service.ClaimService;
import com.yahyaelomari.healthpack.billing.service.InvoiceService;
import com.yahyaelomari.healthpack.billing.service.PaymentSaga;
import com.yahyaelomari.healthpack.billing.service.PaymentService;
import com.yahyaelomari.healthpack.billing.stripe.StripeEventReader;
import com.yahyaelomari.healthpack.common.security.KeycloakRealmRoleConverter;
import java.util.List;
import java.util.Map;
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
 * Who gets past the filter chain. The services are mocks, so any answer but a 401 or 403 means the caller was let in.
 * Whose invoices a patient may open is InvoiceApiTest.
 */
@WebMvcTest({InvoiceController.class, PaymentController.class, ClaimController.class, StripeWebhookController.class})
@Import(SecurityConfig.class)
class AccessRulesTest {

    private static final String ID = "11111111-1111-4111-8111-111111111111";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InvoiceService invoices;

    @MockitoBean
    private InvoiceAccess access;

    @MockitoBean
    private PaymentSaga saga;

    @MockitoBean
    private PaymentService payments;

    @MockitoBean
    private ClaimService claims;

    @MockitoBean
    private StripeEventReader events;

    @BeforeEach
    void itIsTheirOwn() {
        when(access.isPatient(any(), any())).thenReturn(true);
    }

    @ParameterizedTest(name = "{0} {1}: patient {2}, practitioner {3}, admin {4}")
    @CsvSource(textBlock = """
            GET,    /api/v1/invoices?patientId={id},  true,  false, true
            GET,    /api/v1/invoices/{id},            true,  false, true
            GET,    /api/v1/invoices/prices,          false, false, true
            POST,   /api/v1/invoices/{id}/lines,      false, false, true
            DELETE, /api/v1/invoices/{id}/lines/{id}, false, false, true
            POST,   /api/v1/invoices/{id}/issue,      false, false, true
            POST,   /api/v1/invoices/{id}/void,       false, false, true
            POST,   /api/v1/invoices/{id}/payments,   true,  false, false
            GET,    /api/v1/invoices/{id}/payments,   true,  false, true
            GET,    /api/v1/payments,                 false, false, true
            POST,   /api/v1/invoices/{id}/claims,     false, false, true
            GET,    /api/v1/invoices/{id}/claims,     true,  false, true
            POST,   /api/v1/claims/{id}/answer,       false, false, true
            GET,    /api/v1/claims/{id}/fhir,         false, false, true
            GET,    /api/v1/webhooks/stripe,          false, false, false
            POST,   /api/v1/webhooks/other,           false, false, false
            GET,    /api/v1/not-a-thing,              false, false, false
            """)
    void eachRoleReachesOnlyItsOwnEndpoints(
            String method, String path, boolean patient, boolean practitioner, boolean admin) throws Exception {
        assertThat(letsIn(method, path, "PATIENT")).as("PATIENT").isEqualTo(patient);
        assertThat(letsIn(method, path, "PRACTITIONER")).as("PRACTITIONER").isEqualTo(practitioner);
        assertThat(letsIn(method, path, "ADMIN")).as("ADMIN").isEqualTo(admin);
        assertThat(letsIn(method, path, "PHARMACIST")).as("PHARMACIST").isFalse();
        assertThat(letsIn(method, path, "LAB")).as("LAB").isFalse();
    }

    @Test
    void noTokenIsA401() throws Exception {
        mockMvc.perform(request(HttpMethod.GET, "/api/v1/invoices/" + ID)).andExpect(status().isUnauthorized());
    }

    /** It has no token and no CSRF token either. What it sends has to be signed, which is PaymentApiTest. */
    @Test
    void stripeNeedsNoLogin() throws Exception {
        mockMvc.perform(request(HttpMethod.POST, "/api/v1/webhooks/stripe")).andExpect(status().isOk());
    }

    /** The protection against misused logins is off for Stripe alone. */
    @Test
    void anyOtherChangeWithoutATokenIsRefused() throws Exception {
        mockMvc.perform(request(HttpMethod.POST, "/api/v1/invoices/" + ID + "/payments"))
                .andExpect(status().isForbidden());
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
