package com.yahyaelomari.healthpack.patient.config;

import static com.yahyaelomari.healthpack.common.security.Roles.ADMIN;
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

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(http, requests -> requests
                .requestMatchers(HttpMethod.POST, "/api/v1/patients/*/deactivate", "/api/v1/patients/*/reactivate")
                .hasRole(ADMIN)
                .requestMatchers(HttpMethod.POST, "/api/v1/patients/*/record-death")
                .hasRole(PRACTITIONER)
                // PatientController lets a patient in for their own record only
                .requestMatchers(HttpMethod.GET, "/api/v1/patients/*", "/api/v1/patients/*/fhir")
                .hasAnyRole(PATIENT, PRACTITIONER, ADMIN)
                // A pharmacist finds the person at the counter. The list has no contact details, a record does
                .requestMatchers(HttpMethod.GET, "/api/v1/patients")
                .hasAnyRole(PRACTITIONER, ADMIN, PHARMACIST)
                .requestMatchers("/api/v1/patients/**")
                .hasAnyRole(PRACTITIONER, ADMIN));
    }
}
