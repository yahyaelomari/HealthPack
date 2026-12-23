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

    // Not for practitioners: who treats a patient doesn't need to see whether the patient has paid.
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(
                http,
                requests -> requests.requestMatchers("/api/v1/invoices/prices")
                        .hasRole(ADMIN)
                        // InvoiceAccess lets a patient in for their own invoices only
                        .requestMatchers(HttpMethod.GET, "/api/v1/invoices/**")
                        .hasAnyRole(ADMIN, PATIENT)
                        .requestMatchers("/api/v1/invoices/**")
                        .hasRole(ADMIN));
    }
}
