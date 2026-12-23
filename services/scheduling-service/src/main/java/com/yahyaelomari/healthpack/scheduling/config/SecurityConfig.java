package com.yahyaelomari.healthpack.scheduling.config;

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

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(http, requests -> requests
                // It names other people's patients
                .requestMatchers(HttpMethod.GET, "/api/v1/practitioners/*/appointments")
                .hasAnyRole(PRACTITIONER, ADMIN)
                // An address at work is not for patients, and whoever changes it decides who gets the alerts
                .requestMatchers("/api/v1/practitioners/*/contact")
                .hasRole(ADMIN)
                // Anyone logged in can look for a practitioner to book
                .requestMatchers(HttpMethod.GET, "/api/v1/practitioners/**")
                .authenticated()
                .requestMatchers("/api/v1/practitioners/**")
                .hasRole(ADMIN)
                .requestMatchers(
                        HttpMethod.POST, "/api/v1/appointments/*/confirm", "/api/v1/appointments/*/complete")
                .hasAnyRole(PRACTITIONER, ADMIN)
                .requestMatchers(HttpMethod.POST, "/api/v1/slots/hold", "/api/v1/slots/release")
                .hasAnyRole(PATIENT, PRACTITIONER, ADMIN)
                // AppointmentController lets a patient in for their own appointments only
                .requestMatchers("/api/v1/appointments/**")
                .hasAnyRole(PATIENT, PRACTITIONER, ADMIN));
    }
}
