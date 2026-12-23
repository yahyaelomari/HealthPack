package com.yahyaelomari.healthpack.gateway.config;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Hands out the correlation ID at the front door: the service behind the route receives it, and the
 * caller gets it back. Runs before security, so a refused request has one too.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdWebFilter implements WebFilter {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String id =
                CorrelationId.acceptOrCreate(exchange.getRequest().getHeaders().getFirst(CorrelationId.HEADER));
        HttpHeaders answer = exchange.getResponse().getHeaders();
        // Set at the last moment: the service behind the route sends the header too, and the caller should see one.
        exchange.getResponse().beforeCommit(() -> Mono.fromRunnable(() -> answer.set(CorrelationId.HEADER, id)));
        return chain.filter(exchange.mutate()
                .request(request -> request.headers(headers -> headers.set(CorrelationId.HEADER, id)))
                .build());
    }
}
