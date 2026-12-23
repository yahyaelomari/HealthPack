package com.yahyaelomari.healthpack.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

/** Redis being down costs the limit, not the platform: requests still go through, and soon. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"RATE_LIMIT_BURST=1", "REDIS_PORT=1", "LAB_SERVICE_URI=http://localhost:1"})
@AutoConfigureWebTestClient(timeout = "10s")
class RateLimitWithoutRedisTest {

    @Autowired
    private WebTestClient gateway;

    @MockitoBean
    private ReactiveJwtDecoder jwtDecoder;

    @Test
    void requestsStillGoThrough() {
        when(jwtDecoder.decode(anyString()))
                .thenReturn(Mono.just(Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .subject("someone")
                        .build()));

        for (int i = 0; i < 3; i++) {
            long start = System.nanoTime();
            int status = gateway.get()
                    .uri("/api/v1/lab-orders/1")
                    .headers(headers -> headers.setBearerAuth("t"))
                    .exchange()
                    .returnResult(Void.class)
                    .getStatus()
                    .value();

            // Past the limiter, and stopped only because nothing listens behind the lab route
            assertThat(status).isGreaterThanOrEqualTo(HttpStatus.INTERNAL_SERVER_ERROR.value());
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
        }
    }
}
