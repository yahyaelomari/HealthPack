package com.yahyaelomari.healthpack.audit.config;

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

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(
                http,
                requests -> requests.requestMatchers(HttpMethod.GET, "/api/v1/audit/entries")
                        .hasRole(ADMIN)
                        .requestMatchers("/api/v1/audit/verification")
                        .hasRole(ADMIN)
                        // A patient gets their own only: AuditController checks that
                        .requestMatchers(HttpMethod.GET, "/api/v1/audit/patients/*/export")
                        .hasAnyRole(PATIENT, ADMIN));
    }
}
