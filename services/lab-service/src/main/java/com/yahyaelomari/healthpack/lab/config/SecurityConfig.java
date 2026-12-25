package com.yahyaelomari.healthpack.lab.config;

import static com.yahyaelomari.healthpack.common.security.Roles.LAB;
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

    // Lab orders are clinical data: for the people who treat the patient, and for the patient. Not for an admin.
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(
                http,
                requests -> requests
                        // The computer of the laboratory sees its list of work, and never what someone else reported
                        .requestMatchers("/api/v1/lab-results/hl7")
                        .hasRole(LAB)
                        // A practitioner looks at the same list, to see what is still missing
                        .requestMatchers("/api/v1/lab-orders/waiting")
                        .hasAnyRole(LAB, PRACTITIONER)
                        // The controller lets a patient in for their own orders only
                        .requestMatchers(HttpMethod.GET, "/api/v1/lab-orders/**", "/api/v1/lab-results")
                        .hasAnyRole(PATIENT, PRACTITIONER)
                        .requestMatchers("/api/v1/lab-orders/**")
                        .hasRole(PRACTITIONER));
    }
}
