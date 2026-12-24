package com.yahyaelomari.healthpack.chat.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.chat.support.ChatApi;
import com.yahyaelomari.healthpack.chat.support.LiveClient;
import com.yahyaelomari.healthpack.chat.support.OtherServices;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Who gets a live connection. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class TicketHandshakeTest extends AbstractIntegrationTest {

    private static final int OPENED = 101;

    private final Caller patient = OtherServices.patient();

    @LocalServerPort
    private int port;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StringRedisTemplate redis;

    private ChatApi chat;

    @BeforeEach
    void theWebAppIsOpen() {
        redis.delete(redis.keys("chat-ticket:*"));
        chat = new ChatApi(mockMvc);
    }

    @Test
    void aTicketOpensOneConnection() throws Exception {
        String ticket = chat.ticket(patient);

        assertThat(connect(ticket, LiveClient.WEB_APP)).isEqualTo(OPENED);
        assertThat(connect(ticket, LiveClient.WEB_APP)).isEqualTo(401);
    }

    /** Both read it before either can delete it, unless that is one step. */
    @Test
    void usedTwiceAtTheSameMomentItStillOpensOne() throws Exception {
        String ticket = chat.ticket(patient);

        List<Integer> answers = Stream.generate(() -> ticket).limit(8).toList().parallelStream()
                .map(same -> connect(same, LiveClient.WEB_APP))
                .toList();

        assertThat(answers).containsOnlyOnce(OPENED).containsOnly(OPENED, 401);
    }

    @Test
    void withoutAGoodTicketThereIsNoConnection() {
        assertThat(connect(null, LiveClient.WEB_APP)).isEqualTo(401);
        assertThat(connect("", LiveClient.WEB_APP)).isEqualTo(401);
        assertThat(connect("made-up", LiveClient.WEB_APP)).isEqualTo(401);
    }

    @Test
    void anOldTicketOpensNothing() throws Exception {
        String ticket = chat.ticket(patient);
        String key = redis.keys("chat-ticket:*").iterator().next();
        assertThat(redis.getExpire(key)).isBetween(20L, 30L);

        redis.expire(key, Duration.ofMillis(1));
        await().until(() -> !redis.hasKey(key));

        assertThat(connect(ticket, LiveClient.WEB_APP)).isEqualTo(401);
    }

    @Test
    void anotherWebsiteCannotConnect() throws Exception {
        String ticket = chat.ticket(patient);
        for (String origin : List.of(
                "https://evil.example",
                "http://localhost.evil.example:3030",
                "http://localhost:3030.evil.example",
                "https://localhost:3030",
                "null")) {
            assertThat(connect(ticket, origin)).as(origin).isEqualTo(403);
        }

        assertThat(connect(ticket, LiveClient.WEB_APP))
                .as("the ticket is still good")
                .isEqualTo(OPENED);
    }

    @Test
    void whoeverReadsRedisFindsNoTicket() throws Exception {
        String ticket = chat.ticket(patient);

        assertThat(ticket).hasSize(43); // 256 bits
        assertThat(redis.keys("chat-ticket:*"))
                .singleElement()
                .satisfies(key -> assertThat(key).doesNotContain(ticket).matches("chat-ticket:[0-9a-f]{64}"));
    }

    @Test
    void aLoginWithoutARecordGetsNoTicket() throws Exception {
        chat.askForTicket(new Caller("nobody", UUID.randomUUID(), null)).andExpect(status().isForbidden());
    }

    /** @return the status of the answer */
    private int connect(String ticket, String origin) {
        URI address = LiveClient.address(port, ticket);
        try (HttpClient client = HttpClient.newHttpClient()) {
            client.newWebSocketBuilder()
                    .header("Origin", origin)
                    .buildAsync(address, new WebSocket.Listener() {})
                    .join()
                    .abort();
            return OPENED;
        } catch (CompletionException e) {
            if (e.getCause() instanceof WebSocketHandshakeException refused) {
                return refused.getResponse().statusCode();
            }
            throw new IllegalStateException(new IOException("No answer", e));
        }
    }
}
