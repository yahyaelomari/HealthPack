package com.yahyaelomari.healthpack.bff.support;

import com.yahyaelomari.healthpack.bff.BffGraphqlApplication;
import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole BFF, asked over HTTP, with {@link OtherServices} behind it. There is no database container, because this
 * service has no database.
 */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.autoconfigure.exclude=com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration",
            "healthpack.grpc.clinical.deadline=1s"
        })
@Import(AbstractIntegrationTest.Tokens.class)
public abstract class AbstractIntegrationTest {

    protected static final HttpClient HTTP = HttpClient.newHttpClient();
    protected static final JsonMapper JSON = new JsonMapper();

    /** Everything there is about a patient. */
    protected static final String EVERYTHING = """
            fragment Everything on Patient {
              id mrn firstName lastName birthDate deceasedOn closed
              upcomingAppointments { id startsAt endsAt reason practitioner { ...Person } }
              timeline {
                id kind encounterId happenedAt visitType status code text value unit practitioner { ...Person }
              }
              labValues { labOrderId code display value unit referenceLow referenceHigh flag measuredAt }
              prescriptions {
                id code display dosage refillsLeft issuedAt supplyUntil practitioner { ...Person }
              }
            }
            fragment Person on Practitioner { id fullName specialty }
            """;

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void otherServices(DynamicPropertyRegistry properties) {
        for (String service :
                List.of("identity", "patient", "scheduling", "clinical", "lab", "pharmacy", "terminology")) {
            properties.add("spring.grpc.client.channel." + service + ".target", OtherServices::target);
        }
    }

    @BeforeEach
    void startAfresh() {
        OtherServices.reset();
    }

    /** What came back: the status, the JSON, and the correlation ID. */
    public record Answer(int status, JsonNode json, String correlationId) {

        /** @param path as in "/patient/firstName" */
        public JsonNode data(String path) {
            return json.at("/data" + path);
        }

        /** Each as "patients[1] NOT_FOUND", in the order of the answer. */
        public List<String> errors() {
            return errorNodes()
                    .map(error -> pathOf(error) + " "
                            + error.at("/extensions/classification").asString())
                    .toList();
        }

        public List<String> messages() {
            return errorNodes().map(error -> error.path("message").asString()).toList();
        }

        private Stream<JsonNode> errorNodes() {
            return StreamSupport.stream(json.path("errors").spliterator(), false);
        }

        private static String pathOf(JsonNode error) {
            StringBuilder path = new StringBuilder();
            for (JsonNode step : error.path("path")) {
                if (step.isNumber()) {
                    path.append('[').append(step.asInt()).append(']');
                } else {
                    path.append(path.isEmpty() ? "" : ".").append(step.asString());
                }
            }
            return path.toString();
        }
    }

    /** A login that {@link Tokens} understands. */
    protected static String login(String subject, String... roles) {
        return subject + "." + String.join(".", roles);
    }

    /** The same login, with a token that ends then. */
    protected static String until(Instant end, String login) {
        return login + "." + end.toEpochMilli();
    }

    /** A practitioner, whose login nobody linked. */
    protected static String practitioner() {
        return login("doctor", "PRACTITIONER");
    }

    /** A patient whose own record is this one. */
    protected static String patient(UUID own) {
        String subject = UUID.randomUUID().toString();
        OtherServices.link(subject, own, null);
        return login(subject, "PATIENT");
    }

    protected Answer ask(String login, String query) {
        return ask(login, query, Map.of());
    }

    protected Answer ask(String login, String query, Map<String, Object> variables) {
        return send(request(login)
                .POST(HttpRequest.BodyPublishers.ofString(
                        JSON.writeValueAsString(Map.of("query", query, "variables", variables))))
                .build());
    }

    /** A second copy of the whole service, next to the one that Spring's test support started. */
    protected static ConfigurableApplicationContext startAnother(List<String> settings) {
        return new SpringApplicationBuilder(BffGraphqlApplication.class, Tokens.class)
                .run(settings.toArray(String[]::new));
    }

    /** Opens the page of a patient, as the web app's server does. */
    protected EventStream listen(String login, Object patientId) {
        return EventStream.open(HTTP, listenRequest(address("/graphql"), login, patientId));
    }

    protected static HttpRequest listenRequest(URI address, String login, Object patientId) {
        String query = "subscription Changes($id: ID!) { recordChanged(patientId: $id) }";
        return HttpRequest.newBuilder(address)
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .header("Authorization", "Bearer " + login)
                .POST(HttpRequest.BodyPublishers.ofString(
                        JSON.writeValueAsString(Map.of("query", query, "variables", Map.of("id", patientId)))))
                .build();
    }

    protected HttpRequest.Builder request(String login) {
        return HttpRequest.newBuilder(address("/graphql"))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + login);
    }

    protected URI address(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    protected static Answer send(HttpRequest request) {
        try {
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            return new Answer(
                    response.statusCode(),
                    JSON.readTree(response.body().isEmpty() ? "{}" : response.body()),
                    response.headers().firstValue(CorrelationId.HEADER).orElse(null));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /**
     * Reads who somebody is from the token itself, with dots between the parts: a subject, then roles, and a number when
     * the token ends.
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class Tokens {

        @Bean
        JwtDecoder jwtDecoder() {
            return token -> {
                String[] parts = token.split("\\.");
                Jwt.Builder jwt = Jwt.withTokenValue(token)
                        .header("alg", "none")
                        .subject(parts[0])
                        .claim(
                                "realm_access",
                                Map.of("roles", Arrays.stream(parts).skip(1).toList()));
                String last = parts[parts.length - 1];
                if (last.matches("\\d+")) {
                    jwt.expiresAt(Instant.ofEpochMilli(Long.parseLong(last)));
                }
                return jwt.build();
            };
        }
    }
}
