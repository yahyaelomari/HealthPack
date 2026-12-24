package com.yahyaelomari.healthpack.identity.config;

import static com.yahyaelomari.healthpack.common.security.Roles.ADMIN;
import static com.yahyaelomari.healthpack.common.security.Roles.PATIENT;
import static com.yahyaelomari.healthpack.common.security.Roles.PRACTITIONER;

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

    // Linking decides whose records a login can open, so only an admin does it. What a patient allows is their own
    // decision: staff can see it, but nobody can change it for them, an admin included.
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(
                http,
                requests -> requests.requestMatchers(HttpMethod.GET, "/api/v1/identity/me")
                        .authenticated()
                        .requestMatchers("/api/v1/identity/links/**")
                        .hasRole(ADMIN)
                        // The controller lets a patient in for their own consents only
                        .requestMatchers(HttpMethod.GET, "/api/v1/consents", "/api/v1/consents/history")
                        .hasAnyRole(PATIENT, PRACTITIONER, ADMIN)
                        .requestMatchers(HttpMethod.PUT, "/api/v1/consents/*")
                        .hasRole(PATIENT)
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/consents/*")
                        .hasRole(PATIENT));
    }
}
