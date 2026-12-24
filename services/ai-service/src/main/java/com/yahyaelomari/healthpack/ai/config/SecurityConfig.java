package com.yahyaelomari.healthpack.ai.config;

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

    // What a patient asks the assistant is between the two. No practitioner and no admin reads along.
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(
                http,
                requests -> requests
                        // The controller lets a patient in for their own questions only
                        .requestMatchers(HttpMethod.GET, "/api/v1/ai/questions")
                        .hasRole(PATIENT));
    }
}
