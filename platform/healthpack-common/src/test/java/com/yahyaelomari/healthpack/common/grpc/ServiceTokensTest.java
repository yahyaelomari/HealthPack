package com.yahyaelomari.healthpack.common.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

/** Against a small HTTP server that answers like Keycloak's token endpoint. */
class ServiceTokensTest {

    private final AtomicInteger requests = new AtomicInteger();
    private volatile int status = 200;
    private volatile int expiresIn = 300;

    private HttpServer keycloak;
    private ServiceTokens tokens;

    @BeforeEach
    void startKeycloak() throws IOException {
        keycloak = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        keycloak.createContext("/token", exchange -> {
            String body = "{\"access_token\":\"token-%d\",\"token_type\":\"Bearer\",\"expires_in\":%d}"
                    .formatted(requests.incrementAndGet(), expiresIn);
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        keycloak.start();

        InMemoryClientRegistrationRepository registrations =
                new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("healthpack")
                        .clientId("healthpack-services")
                        .clientSecret("test")
                        .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                        .tokenUri("http://localhost:" + keycloak.getAddress().getPort() + "/token")
                        .build());
        tokens = ServiceTokens.fromKeycloak(
                registrations, new InMemoryOAuth2AuthorizedClientService(registrations), Duration.ofSeconds(2));
    }

    @AfterEach
    void stopKeycloak() {
        keycloak.stop(0);
    }

    @Test
    void aTokenIsReusedUntilItExpires() {
        assertThat(tokens.get()).isEqualTo("token-1");
        assertThat(tokens.get()).isEqualTo("token-1");
        assertThat(requests).hasValue(1);
    }

    @Test
    void anExpiredTokenIsReplaced() {
        expiresIn = 1; // shorter than the minute Spring keeps as a margin
        assertThat(tokens.get()).isEqualTo("token-1");
        assertThat(tokens.get()).isEqualTo("token-2");
    }

    @Test
    void whenKeycloakFailsTheCallCountsAsUnavailable() {
        status = 500;
        assertUnavailable();
        keycloak.stop(0);
        assertUnavailable();
    }

    @Test
    void whenThereIsNoTokenToBeHadTheCallCountsAsUnavailable() {
        assertUnavailable(new ServiceTokens(request -> null));
    }

    private void assertUnavailable() {
        assertUnavailable(tokens);
    }

    private static void assertUnavailable(ServiceTokens tokens) {
        assertThatThrownBy(tokens::get)
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        ex -> assertThat(ex.getStatus().getCode()).isEqualTo(Status.Code.UNAVAILABLE));
    }
}
