package com.yahyaelomari.healthpack.identity.config;

import static com.yahyaelomari.healthpack.common.security.Roles.ADMIN;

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

    // Linking decides whose records a login can open, so only an admin does it.
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(
                http,
                requests -> requests.requestMatchers(HttpMethod.GET, "/api/v1/identity/me")
                        .authenticated()
                        .requestMatchers("/api/v1/identity/links/**")
                        .hasRole(ADMIN));
    }
}
