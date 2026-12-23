package com.yahyaelomari.healthpack.notification.config;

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
                requests -> requests
                        // PreferenceController lets a patient in for their own preferences only
                        .requestMatchers("/api/v1/notifications/preferences/**")
                        .hasAnyRole(PATIENT, ADMIN)
                        // The same goes for the browsers a patient subscribes
                        .requestMatchers("/api/v1/push-subscriptions/**")
                        .hasRole(PATIENT)
                        .requestMatchers(HttpMethod.GET, "/api/v1/notifications")
                        .hasRole(ADMIN));
    }
}
