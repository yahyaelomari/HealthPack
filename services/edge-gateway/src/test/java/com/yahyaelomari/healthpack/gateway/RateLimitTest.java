package com.yahyaelomari.healthpack.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.redis.testcontainers.RedisContainer;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

/**
 * The limit against a real Redis. Nothing listens behind the lab route, so a request that gets past
 * the limit ends in a server error; only 429 means the limiter stopped it.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "RATE_LIMIT_PER_SECOND=1",
            "RATE_LIMIT_BURST=3",
            "LAB_SERVICE_URI=http://localhost:1",
            "BILLING_SERVICE_URI=http://localhost:1",
            "TRUSTED_PROXIES=1", // as in production, where Caddy stands in front
        })
@AutoConfigureWebTestClient
class RateLimitTest {

    // Started once and never stopped here: Ryuk removes it when the test run ends.
    static final RedisContainer REDIS = new RedisContainer("redis:8-alpine");

    static {
        REDIS.start();
    }

    @DynamicPropertySource
    static void useThisRedis(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", REDIS::getRedisHost);
        registry.add("spring.data.redis.port", REDIS::getRedisPort);
    }

    @Autowired
    private WebTestClient gateway;

    @MockitoBean
    private ReactiveJwtDecoder jwtDecoder;

    @BeforeEach
    void anyTokenIsAUserOfThatName() {
        when(jwtDecoder.decode(anyString())).thenAnswer(call -> {
            String name = call.getArgument(0);
            return Mono.just(
                    Jwt.withTokenValue(name).header("alg", "none").subject(name).build());
        });
    }

    @Test
    void aBurstAboveTheLimitIsStoppedForThatUserOnly() {
        String busy = UUID.randomUUID().toString();
        String calm = UUID.randomUUID().toString();

        // Ten at once: three from the burst, and one more for each second this takes
        long stopped = IntStream.range(0, 10)
                .map(i -> statusFor(busy))
                .filter(status -> status == HttpStatus.TOO_MANY_REQUESTS.value())
                .count();

        assertThat(stopped).isPositive();
        assertThat(statusFor(calm)).isNotEqualTo(HttpStatus.TOO_MANY_REQUESTS.value());
    }

    @Test
    void theAnswerSaysHowMuchIsLeft() {
        gateway.get()
                .uri("/api/v1/lab-orders/1")
                .headers(headers -> headers.setBearerAuth(UUID.randomUUID().toString()))
                .exchange()
                .expectHeader()
                .valueEquals("X-RateLimit-Burst-Capacity", "3")
                .expectHeader()
                .valueEquals("X-RateLimit-Remaining", "2");
    }

    /** Stripe and the live chat come without a login. One busy address must not use up what the others need. */
    @Test
    void withoutALoginEachAddressHasALimitOfItsOwn() {
        long stopped = IntStream.range(0, 10)
                .map(i -> statusFrom("203.0.113.7"))
                .filter(status -> status == HttpStatus.TOO_MANY_REQUESTS.value())
                .count();

        assertThat(stopped).isPositive();
        // The whole burst, because one request alone can also be the one that each second adds
        assertThat(IntStream.range(0, 3).map(i -> statusFrom("203.0.113.8")))
                .doesNotContain(HttpStatus.TOO_MANY_REQUESTS.value());
    }

    /** Caddy adds the real address at the end. Whatever the caller wrote before it is not looked at. */
    @Test
    void anInventedAddressInFrontIsNoNewLimit() {
        long stopped = IntStream.range(0, 10)
                .map(i -> statusFrom("198.51.100." + i + ", 203.0.113.9"))
                .filter(status -> status == HttpStatus.TOO_MANY_REQUESTS.value())
                .count();

        assertThat(stopped).isPositive();
    }

    private int statusFrom(String forwardedFor) {
        return gateway.post()
                .uri("/api/v1/webhooks/stripe")
                .header("X-Forwarded-For", forwardedFor)
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value();
    }

    private int statusFor(String user) {
        return gateway.get()
                .uri("/api/v1/lab-orders/1")
                .headers(headers -> headers.setBearerAuth(user))
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value();
    }
}
