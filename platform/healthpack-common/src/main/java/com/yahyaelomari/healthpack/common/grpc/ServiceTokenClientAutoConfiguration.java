package com.yahyaelomari.healthpack.common.grpc;

import io.grpc.ClientInterceptor;
import java.time.Duration;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.grpc.client.GlobalClientInterceptor;
import org.springframework.grpc.client.interceptor.security.BearerTokenAuthenticationInterceptor;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

/** Puts the service's own token on every gRPC call it makes. Active in services that register the "healthpack" client. */
@AutoConfiguration
@ConditionalOnClass({BearerTokenAuthenticationInterceptor.class, OAuth2AuthorizedClientService.class})
@ConditionalOnProperty("spring.security.oauth2.client.registration.healthpack.client-id")
public class ServiceTokenClientAutoConfiguration {

    @Bean
    @GlobalClientInterceptor
    ClientInterceptor serviceTokenInterceptor(
            ClientRegistrationRepository registrations,
            OAuth2AuthorizedClientService tokens,
            @Value("${healthpack.service-token.timeout:2s}") Duration timeout) {
        Supplier<String> token = ServiceTokens.fromKeycloak(registrations, tokens, timeout);
        return new BearerTokenAuthenticationInterceptor(token);
    }
}
