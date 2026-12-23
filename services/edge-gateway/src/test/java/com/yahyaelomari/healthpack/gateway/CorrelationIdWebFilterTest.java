package com.yahyaelomari.healthpack.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.gateway.config.CorrelationIdWebFilter;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

class CorrelationIdWebFilterTest {

    private final CorrelationIdWebFilter filter = new CorrelationIdWebFilter();

    @Test
    void aRequestWithoutAnIdGetsOneAndTheCallerSeesIt() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/patients"));

        String passedOn = passThrough(exchange);

        assertThat(UUID.fromString(passedOn)).isNotNull();
        assertThat(exchange.getResponse().getHeaders().get(CorrelationId.HEADER))
                .containsExactly(passedOn);
    }

    @Test
    void theCallersOwnIdIsKept() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/patients").header(CorrelationId.HEADER, "web-app-0001"));

        assertThat(passThrough(exchange)).isEqualTo("web-app-0001");
        assertThat(exchange.getResponse().getHeaders().get(CorrelationId.HEADER))
                .containsExactly("web-app-0001");
    }

    /** Plays the service behind the route, which also sends the header back. Returns the ID it received. */
    private String passThrough(MockServerWebExchange exchange) {
        AtomicReference<String> received = new AtomicReference<>();
        filter.filter(exchange, passed -> {
                    String id = passed.getRequest().getHeaders().getFirst(CorrelationId.HEADER);
                    received.set(id);
                    passed.getResponse().getHeaders().add(CorrelationId.HEADER, id);
                    return passed.getResponse().setComplete();
                })
                .block();
        return received.get();
    }
}
