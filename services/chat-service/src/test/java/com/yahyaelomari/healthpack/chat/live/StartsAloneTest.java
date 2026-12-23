package com.yahyaelomari.healthpack.chat.live;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.ConfigurableApplicationContext;

/** After a power cut everything starts at once, and this service is often faster than RabbitMQ. */
class StartsAloneTest extends AbstractIntegrationTest {

    private static final int NOBODY = 1;

    @Test
    void itNeedsOnlyItsDatabaseToStart() throws Exception {
        try (ConfigurableApplicationContext copy = startCopy(Map.of(
                "spring.data.redis.port",
                NOBODY,
                "spring.rabbitmq.port",
                NOBODY,
                "healthpack.chat.stomp-relay.port",
                NOBODY,
                "spring.kafka.bootstrap-servers",
                "localhost:" + NOBODY,
                "spring.kafka.listener.auto-startup",
                true,
                "healthpack.scheduled-jobs.enabled",
                true))) {
            assertThat(statusOf(copy, "/actuator/health/liveness")).isEqualTo(200);
            assertThat(statusOf(copy, "/v3/api-docs")).isEqualTo(200);
            assertThat(statusOf(copy, "/api/v1/chat/rooms")).isEqualTo(401);
        }
    }

    private static int statusOf(ConfigurableApplicationContext copy, String path)
            throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + portOf(copy) + path))
                    .build();
            return client.send(request, BodyHandlers.discarding()).statusCode();
        }
    }
}
