package com.yahyaelomari.healthpack.chat.config;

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

    // What people write here is clinical data: only for the two who write. Not for an admin.
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(
                http,
                requests -> requests
                        // A browser can't send a token here. TicketHandshake lets nobody in without a ticket
                        .requestMatchers(HttpMethod.GET, WebSocketConfig.ENDPOINT)
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/chat/rooms/*/close")
                        .hasRole(PRACTITIONER)
                        // Everything below looks for the rooms of the caller only
                        .requestMatchers("/api/v1/chat/**")
                        .hasAnyRole(PATIENT, PRACTITIONER));
    }
}
