package com.yahyaelomari.healthpack.billing.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.billing.support.AbstractPaymentTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** Without an account at Stripe the service starts, and everything but paying online works. */
@TestPropertySource(properties = {"healthpack.stripe.api-key=", "healthpack.stripe.webhook-secret="})
class PaymentsNotSetUpTest extends AbstractPaymentTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder tokens;

    @Test
    void payingIsRefusedWithAPlainSentence() throws Exception {
        UUID invoice = issued();

        mockMvc.perform(post("/api/v1/invoices/{id}/payments", invoice)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_PATIENT"))))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value(containsString("Paying online isn't possible yet")));

        assertThat(payments.count()).isZero();
    }

    @Test
    void nobodyIsBelievedToBeStripe() throws Exception {
        mockMvc.perform(post("/api/v1/webhooks/stripe").content("{}").header("Stripe-Signature", signatureOf("{}")))
                .andExpect(status().isBadRequest());
    }

    /** Stripe's endpoint has a rule of its own about CSRF. The rule for everyone else has to survive that. */
    @Test
    void aChangeWithARealTokenNeedsNothingBesides() throws Exception {
        when(tokens.decode("a-token"))
                .thenReturn(Jwt.withTokenValue("a-token")
                        .header("alg", "none")
                        .subject("an-administrator")
                        .claim("realm_access", Map.of("roles", List.of("ADMIN")))
                        .build());

        mockMvc.perform(post("/api/v1/invoices/{id}/issue", draft()).header("Authorization", "Bearer a-token"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/invoices/{id}/issue", draft())).andExpect(status().isForbidden());
    }

    @Test
    void anInvoiceCanStillBeMadeVoid() {
        UUID invoice = issued();

        assertThat(invoiceService.markVoid(invoice, "a mistake").voidReason()).isEqualTo("a mistake");
    }
}
