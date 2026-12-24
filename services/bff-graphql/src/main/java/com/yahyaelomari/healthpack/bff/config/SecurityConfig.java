package com.yahyaelomari.healthpack.bff.config;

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

/**
 * Who may ask at all. Everything goes through one address, so who sees which field is decided field by field: whose
 * record it may be in PatientQueries, and which parts of it in {@code Part}.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(
                http,
                requests -> requests.requestMatchers(HttpMethod.POST, "/graphql")
                        .hasAnyRole(PATIENT, PRACTITIONER, ADMIN, PHARMACIST)
                        // Only the empty page. Its queries need a token like all others, and it is off by default
                        .requestMatchers(HttpMethod.GET, "/graphiql")
                        .permitAll());
    }
}
