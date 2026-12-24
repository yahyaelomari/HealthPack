package com.yahyaelomari.healthpack.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jwt.JWTParser;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import java.text.ParseException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;

/**
 * A real Keycloak container, imported from the same realm export already
 * verified in Feat #10 — not a mock JWT, an actual token issued by an actual
 * Keycloak, validated by the actual {@link com.yahyaelomari.healthpack.gateway.config.SecurityConfig}.
 *
 * <p>Unlike the gateway's own route list (see {@link GatewayRoutingTest}'s
 * javadoc), the resource-server properties here are a plain scalar string
 * each, and {@code @DynamicPropertySource} overrides those without any of
 * the trouble the indexed route list gave — this is the ordinary, well-worn
 * path for pointing a resource server at a Testcontainers Keycloak.
 *
 * <p>This test only checks that the security layer itself is doing its job —
 * rejecting no token, accepting a real one. What happens after that (does
 * the request actually reach a downstream service) is {@link GatewayRoutingTest}'s
 * concern, not this one's.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class GatewayJwtSecurityTest {

    // Started once and never stopped here: Ryuk removes it when the test run ends.
    static final KeycloakContainer KEYCLOAK = new KeycloakContainer("quay.io/keycloak/keycloak:26.4")
            .withRealmImportFile("healthpack-realm.json");

    static {
        KEYCLOAK.start();
    }

    @DynamicPropertySource
    static void overrideIssuer(DynamicPropertyRegistry registry) {
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri",
                () -> KEYCLOAK.getIssuerUrl("healthpack"));
        registry.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> KEYCLOAK.getJwksUri("healthpack"));
    }

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void aRequestWithNoTokenIsRejected() {
        webTestClient.get().uri("/api/v1/patients/123")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    /** The ticket in its address is checked by chat-service, which isn't there in this test. */
    @Test
    void onlyTheLiveConnectionOfTheChatNeedsNoToken() {
        webTestClient.get().uri("/ws/chat?ticket=x")
                .exchange()
                .expectStatus().value(status -> assertThat(status).isNotIn(401, 403));

        webTestClient.post().uri("/ws/chat").exchange().expectStatus().isUnauthorized();
        webTestClient.get().uri("/ws/chat/other").exchange().expectStatus().isUnauthorized();
        webTestClient.post().uri("/api/v1/chat/tickets").exchange().expectStatus().isUnauthorized();
    }

    /** Nothing listens on the port of billing-service here, so anything but a refusal means that it was let through. */
    @Test
    void onlyTheMessagesOfStripeNeedNoToken() {
        webTestClient.post().uri("/api/v1/webhooks/stripe")
                .exchange()
                .expectStatus().value(status -> assertThat(status).isNotIn(401, 403));

        webTestClient.get().uri("/api/v1/webhooks/stripe").exchange().expectStatus().isUnauthorized();
        webTestClient.post().uri("/api/v1/webhooks/other").exchange().expectStatus().isUnauthorized();
        webTestClient.get().uri("/api/v1/invoices").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void aRequestWithARealTokenPassesAuthentication() {
        String token = KEYCLOAK.getAccessToken("healthpack", "healthpack-web", "dr.doe", "changeit");

        webTestClient.get().uri("/api/v1/patients/123")
                .headers(headers -> headers.setBearerAuth(token))
                .exchange()
                // Not asserting 200: nothing is listening on patient-service's
                // real port in this test, so the gateway will fail to connect
                // downstream. What matters here is that it got past security
                // to attempt that at all, rather than being turned back at 401.
                .expectStatus().value(status -> org.assertj.core.api.Assertions.assertThat(status)
                        .isNotEqualTo(HttpStatus.UNAUTHORIZED.value()));
    }

    /** What the gRPC servers rely on: Keycloak gives SERVICE to the services' client and to no person. */
    @Test
    void onlyTheServicesClientGetsTheServiceRole() throws ParseException {
        String serviceToken = WebTestClient.bindToServer()
                .baseUrl(KEYCLOAK.getIssuerUrl("healthpack"))
                .build()
                .post()
                .uri("/protocol/openid-connect/token")
                .body(BodyInserters.fromFormData("grant_type", "client_credentials")
                        .with("client_id", "healthpack-services")
                        .with("client_secret", "healthpack-services"))
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(new ParameterizedTypeReference<Map<String, Object>>() {})
                .returnResult()
                .getResponseBody()
                .get("access_token")
                .toString();

        assertThat(realmRoles(serviceToken)).containsExactly("SERVICE");
        for (String user : List.of("pat.jones", "dr.doe", "admin.user")) {
            String token = KEYCLOAK.getAccessToken("healthpack", "healthpack-web", user, "changeit");
            assertThat(realmRoles(token)).as(user).isNotEmpty().doesNotContain("SERVICE");
        }
    }

    private static List<String> realmRoles(String token) throws ParseException {
        Object roles = JWTParser.parse(token).getJWTClaimsSet().getJSONObjectClaim("realm_access").get("roles");
        return ((List<?>) roles).stream().map(String::valueOf).toList();
    }

    @Test
    void onlyTheHealthProbesNeedNoToken() {
        webTestClient.get().uri("/actuator/health/liveness").exchange().expectStatus().isOk();
        webTestClient.get().uri("/actuator/health/readiness").exchange().expectStatus().isOk();
        webTestClient.get().uri("/actuator/health").exchange().expectStatus().isUnauthorized();
    }

    @Test
    void theOtherActuatorPagesAreForAdmins() {
        for (String user : List.of("pat.jones", "dr.doe")) {
            assertThat(statusOf("/actuator/health", user)).as(user).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(statusOf("/actuator/metrics", user)).as(user).isEqualTo(HttpStatus.FORBIDDEN);
        }
        assertThat(statusOf("/actuator/metrics", "admin.user")).isEqualTo(HttpStatus.OK);
    }

    private HttpStatusCode statusOf(String path, String user) {
        String token = KEYCLOAK.getAccessToken("healthpack", "healthpack-web", user, "changeit");
        return webTestClient.get().uri(path)
                .headers(headers -> headers.setBearerAuth(token))
                .exchange()
                .returnResult(Void.class)
                .getStatus();
    }
}
