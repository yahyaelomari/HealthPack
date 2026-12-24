package com.yahyaelomari.healthpack.common.security;

import jakarta.servlet.DispatcherType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * The part of the filter chain that is the same in every REST service. Each service adds its own
 * rules on top, and a path no rule mentions is refused: forgetting a rule locks an endpoint, it
 * never opens one.
 */
public final class ServiceSecurity {

    // Reachable without a token: the API documentation, and the two health probes that only say "up" or "down".
    private static final String[] PUBLIC_PATHS = {
        "/swagger-ui/**",
        "/swagger-ui.html",
        "/v3/api-docs/**",
        "/actuator/health/liveness",
        "/actuator/health/readiness"
    };

    private ServiceSecurity() {}

    /** @param rules the service's own paths and the roles they need, most specific first */
    public static SecurityFilterChain build(
            HttpSecurity http,
            Customizer<AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry> rules)
            throws Exception {
        http.authorizeHttpRequests(requests -> {
                    // An error keeps its own status. Without this, a 500 is re-checked at /error and leaves as a 403.
                    requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    requests.requestMatchers(PUBLIC_PATHS).permitAll();
                    requests.requestMatchers("/actuator/**").hasRole(Roles.ADMIN);
                    rules.customize(requests);
                    requests.anyRequest().denyAll();
                })
                // Every request brings its own token, so there is no session to keep.
                .sessionManagement(sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()));
        return http.build();
    }
}
