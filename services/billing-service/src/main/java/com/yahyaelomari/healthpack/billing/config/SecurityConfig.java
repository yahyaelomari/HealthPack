package com.yahyaelomari.healthpack.billing.config;

import static com.yahyaelomari.healthpack.common.security.Roles.ADMIN;
import static com.yahyaelomari.healthpack.common.security.Roles.PATIENT;

import com.yahyaelomari.healthpack.common.security.ServiceSecurity;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

/** Who may call what. The public paths and the JWT check are in {@link ServiceSecurity}. */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String STRIPE = "/api/v1/webhooks/stripe";

    // Not for practitioners: who treats a patient doesn't need to see whether the patient has paid.
    @Bean
    @SuppressWarnings("java:S4502") // Yahya accepted this one exception, for the reason in the next comment
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        // CSRF protection is against pages that misuse a browser's login. Stripe has neither a browser nor a login
        // here:
        // it signs what it sends, and StripeWebhookController refuses everything without that signature
        http.csrf(csrf -> csrf.ignoringRequestMatchers(STRIPE));
        return ServiceSecurity.build(
                http,
                requests -> requests.requestMatchers(HttpMethod.POST, STRIPE)
                        .permitAll()
                        .requestMatchers("/api/v1/invoices/prices")
                        .hasRole(ADMIN)
                        .requestMatchers(HttpMethod.POST, "/api/v1/invoices/*/payments")
                        .hasRole(PATIENT)
                        // InvoiceAccess lets a patient in for their own invoices only
                        .requestMatchers(HttpMethod.GET, "/api/v1/invoices/**")
                        .hasAnyRole(ADMIN, PATIENT)
                        .requestMatchers("/api/v1/invoices/**", "/api/v1/claims/**")
                        .hasRole(ADMIN)
                        .requestMatchers(HttpMethod.GET, "/api/v1/payments")
                        .hasRole(ADMIN));
    }
}
