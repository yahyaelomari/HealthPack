package com.yahyaelomari.healthpack.gateway;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.anyUrl;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.http.Fault;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.netty.http.client.HttpClient;
import reactor.netty.transport.NameResolverProvider;

/** What a caller sees, and what a service gets to feel, when that service is down, broken or slow. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "RESPONSE_TIMEOUT=500ms",
            "AUDIT_RESPONSE_TIMEOUT_MS=5000",
            "healthpack.circuit-breaker.quiet-time=300ms",
            "BILLING_SERVICE_URI=http://localhost:1", // nobody listens there
            "RATE_LIMIT_PER_SECOND=1000", // a Redis of development may run here, and this is not about the limit
            "RATE_LIMIT_BURST=1000",
        })
@AutoConfigureMetrics
@AutoConfigureWebTestClient
@ActiveProfiles("test")
class ServiceDownTest {

    private static final int ENOUGH_CALLS = 10;
    private static final int MANY_PEOPLE = 100;
    private static final String PATIENT = "/api/v1/patients/123";

    private static final WireMockServer SERVICE =
            new WireMockServer(WireMockConfiguration.options().dynamicPort().containerThreads(MANY_PEOPLE + 20));

    @Autowired
    private WebTestClient caller;

    @Autowired
    private CircuitBreakerRegistry breakers;

    @Autowired
    private MeterRegistry meters;

    @Autowired
    private HttpClient toTheServices;

    @DynamicPropertySource
    static void services(DynamicPropertyRegistry properties) {
        SERVICE.start();
        properties.add("PATIENT_SERVICE_URI", SERVICE::baseUrl);
        properties.add("LAB_SERVICE_URI", SERVICE::baseUrl);
        properties.add("AUDIT_SERVICE_URI", SERVICE::baseUrl);
    }

    @AfterAll
    static void stop() {
        SERVICE.stop();
    }

    @BeforeEach
    void startOver() {
        SERVICE.resetAll();
        breakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    @Test
    void aServiceThatIsNotThereIsA503ThatCanBeShown() {
        caller.get()
                .uri("/api/v1/invoices/1")
                .exchange()
                .expectStatus()
                .isEqualTo(503)
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectHeader()
                .exists("X-Correlation-Id")
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo(503)
                .jsonPath("$.detail")
                .isEqualTo("A part of HealthPack does not answer right now. Please try again in a moment.");
    }

    @Test
    void aServiceThatHangsUpIsA503Too() {
        SERVICE.stubFor(get(anyUrl()).willReturn(aResponse().withFault(Fault.EMPTY_RESPONSE)));

        assertThat(statusOf(PATIENT)).isEqualTo(503);
    }

    @Test
    void nobodyWaitsForeverForASlowService() {
        SERVICE.stubFor(get(anyUrl()).willReturn(aResponse().withFixedDelay(2_000)));

        assertThat(statusOf(PATIENT)).isEqualTo(504);
        // Reading the whole audit log may take longer
        assertThat(statusOf("/api/v1/audit/entries")).isEqualTo(200);
    }

    @Test
    void afterManyFailuresTheServiceIsLeftAloneAndThenAskedAgain() {
        SERVICE.stubFor(get(anyUrl()).willReturn(aResponse().withFault(Fault.EMPTY_RESPONSE)));
        ask(ENOUGH_CALLS);
        SERVICE.resetRequests();

        assertThat(statusOf(PATIENT)).isEqualTo(503);
        SERVICE.verify(0, anyRequestedFor(anyUrl()));
        assertThat(open("patient-service")).isEqualTo(1);

        SERVICE.stubFor(get(anyUrl()).willReturn(aResponse()));
        assertThat(statusOf("/api/v1/lab-orders")).isEqualTo(200); // a route of its own, so a breaker of its own
        await().atMost(Duration.ofSeconds(5)).until(() -> statusOf(PATIENT) == 200);
    }

    @Test
    void manyPeopleAtTheSameMomentAreNoOutage() throws Exception {
        SERVICE.stubFor(get(anyUrl()).willReturn(aResponse().withFixedDelay(200)));

        List<Future<Integer>> answers;
        try (ExecutorService people = Executors.newFixedThreadPool(MANY_PEOPLE)) {
            answers = people.invokeAll(Collections.nCopies(MANY_PEOPLE, () -> statusOf(PATIENT)));
        }

        assertThat(answers).extracting(Future::get).containsOnly(200);
        assertThat(open("patient-service")).isZero();
    }

    @Test
    void anErrorThatAServiceAnswersWithIsPassedOnAndIsNoOutage() {
        SERVICE.stubFor(get(anyUrl()).willReturn(aResponse().withStatus(503).withBody("its own words")));
        ask(2 * ENOUGH_CALLS);

        caller.get()
                .uri(PATIENT)
                .exchange()
                .expectStatus()
                .isEqualTo(503)
                .expectBody(String.class)
                .isEqualTo("its own words");
        assertThat(open("patient-service")).isZero();
    }

    @Test
    void theGatewayTakesTurnsBetweenTheCopiesOfAServiceAndSoonFindsNewOnes() {
        NameResolverProvider addresses = toTheServices.configuration().getNameResolverProvider();

        assertThat(addresses.isRoundRobinSelection()).isTrue();
        assertThat(addresses.cacheMaxTimeToLive()).isEqualTo(Duration.ofSeconds(5));
    }

    private void ask(int times) {
        IntStream.range(0, times).forEach(number -> statusOf(PATIENT));
    }

    private int statusOf(String path) {
        return caller.get()
                .uri(path)
                .exchange()
                .returnResult(Void.class)
                .getStatus()
                .value();
    }

    private double open(String route) {
        return meters.get("resilience4j.circuitbreaker.state")
                .tag("name", route)
                .tag("state", "open")
                .gauge()
                .value();
    }

    @TestConfiguration
    static class PermissiveSecurityConfig {

        @Bean
        SecurityWebFilterChain permitAll(ServerHttpSecurity http) {
            return http.authorizeExchange(exchanges -> exchanges.anyExchange().permitAll())
                    .csrf(ServerHttpSecurity.CsrfSpec::disable)
                    .build();
        }
    }
}
