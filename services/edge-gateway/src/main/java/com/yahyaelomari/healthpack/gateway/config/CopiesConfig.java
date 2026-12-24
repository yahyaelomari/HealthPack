package com.yahyaelomari.healthpack.gateway.config;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Shares the requests among all copies of a service. Left alone, the gateway takes the first address of a name for every
 * connection, and remembers it as long as the name server says: ten minutes in Docker.
 */
@Configuration
public class CopiesConfig {

    @Bean
    HttpClientCustomizer everyCopyOfAService(@Value("${healthpack.gateway.remember-addresses}") Duration remember) {
        return client ->
                client.resolver(names -> names.roundRobinSelection(true).cacheMaxTimeToLive(remember));
    }
}
