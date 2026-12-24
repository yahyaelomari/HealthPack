package com.yahyaelomari.healthpack.gateway.config;

import jakarta.annotation.Nullable;
import java.net.InetSocketAddress;
import java.security.Principal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.support.ipresolver.RemoteAddressResolver;
import org.springframework.cloud.gateway.support.ipresolver.XForwardedRemoteAddressResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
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
     * <p>Behind a proxy every connection comes from that proxy, so all callers would share one bucket. The
     * proxy writes the real address at the end of X-Forwarded-For. What stands before it comes from the
     * caller, who can write anything there and would get a new bucket each time, so it is never used.
     *
     * @param proxies how many proxies of our own stand in front. With 0 the header isn't looked at
     */
    @Bean
    @Primary
    KeyResolver callerKeyResolver(@Value("${healthpack.gateway.trusted-proxies}") int proxies) {
        RemoteAddressResolver addresses = proxies == 0
                ? new RemoteAddressResolver() {} // the address of the connection
                : XForwardedRemoteAddressResolver.maxTrustedIndex(proxies);
        return exchange -> exchange.getPrincipal()
                .map(Principal::getName)
                .map(subject -> "user:" + subject)
                .switchIfEmpty(Mono.fromSupplier(() -> "address:" + address(addresses.resolve(exchange))));
    }

    private static String address(@Nullable InetSocketAddress remote) {
        return remote == null || remote.getAddress() == null
                ? "unknown"
                : remote.getAddress().getHostAddress();
    }
}
