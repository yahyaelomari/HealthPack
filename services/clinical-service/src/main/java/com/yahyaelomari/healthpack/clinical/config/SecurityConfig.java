package com.yahyaelomari.healthpack.clinical.config;

import static com.yahyaelomari.healthpack.common.security.Roles.PRACTITIONER;

import com.yahyaelomari.healthpack.common.security.ServiceSecurity;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

/** Who may call what. The public paths and the JWT check are in {@link ServiceSecurity}. */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // Clinical data is for the people who treat the patient. An admin runs the clinic and has no reason to read it.
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(http, requests -> requests
                .requestMatchers("/api/v1/encounters/**", "/api/v1/conditions/**")
                .hasRole(PRACTITIONER));
    }
}
