package com.yahyaelomari.healthpack.gateway.config;

import java.net.InetSocketAddress;
import java.security.Principal;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Whose bucket a request is counted in. The buckets themselves are in Redis, so the limit holds
 * across several copies of the gateway; their size is set in application.properties.
 */
@Configuration
public class RateLimitConfig {

    /**
     * A logged-in caller is counted by the ID in their token, so people behind one hospital address
     * don't use up each other's limit. A request without a login is counted by its address.
     *
     * <p>The address is the connection's own, never X-Forwarded-For: a caller can write anything in
     * that header and would get a new bucket each time.
     */
    @Bean
    @Primary
    KeyResolver callerKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .map(Principal::getName)
                .map(subject -> "user:" + subject)
                .switchIfEmpty(Mono.fromSupplier(() -> "address:" + address(exchange)));
    }

    private static String address(ServerWebExchange exchange) {
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        return remote == null || remote.getAddress() == null
                ? "unknown"
                : remote.getAddress().getHostAddress();
    }
}
