package com.yahyaelomari.healthpack.pharmacy.config;

import static com.yahyaelomari.healthpack.common.security.Roles.PATIENT;
import static com.yahyaelomari.healthpack.common.security.Roles.PHARMACIST;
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

    // Whoever prescribes a drug doesn't hand it out, and the other way round. Clinical data, so nothing for an admin.
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(
                http,
                requests -> requests
                        // The controller lets a patient in for their own prescriptions only
                        .requestMatchers(HttpMethod.GET, "/api/v1/prescriptions/**")
                        .hasAnyRole(PATIENT, PRACTITIONER, PHARMACIST)
                        .requestMatchers("/api/v1/prescriptions/*/dispense")
                        .hasRole(PHARMACIST)
                        .requestMatchers("/api/v1/prescriptions/**")
                        .hasRole(PRACTITIONER));
    }
}
