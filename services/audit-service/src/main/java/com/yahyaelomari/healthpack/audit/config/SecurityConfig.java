package com.yahyaelomari.healthpack.audit.config;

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

    /** No endpoint yet, so everything else is closed. */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return ServiceSecurity.build(http, requests -> {});
    }
}
