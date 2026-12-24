package com.yahyaelomari.healthpack.chat.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.chat.support.ChatApi;
import com.yahyaelomari.healthpack.chat.support.LiveClient;
import com.yahyaelomari.healthpack.chat.support.LiveClient.Frames;
import com.yahyaelomari.healthpack.chat.support.OtherServices;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Each connection costs one to RabbitMQ too, so a login has only a few of them on one copy of the service. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "healthpack.chat.connections-per-login=5")
@AutoConfigureMockMvc
class MostConnectionsTest extends AbstractIntegrationTest {

    /** What the web app looks for. With this code it must not connect again by itself. */
    private static final int OPENED_ELSEWHERE = 4001;

    private final Caller patient = OtherServices.patient();
    private final Caller practitioner = OtherServices.practitioner();
    private final List<LiveClient> tabs = new ArrayList<>();

    @LocalServerPort
    private int port;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StringRedisTemplate redis;

    private ChatApi chat;
    private UUID room;
    private LiveClient practitionerLive;

    @BeforeEach
    void thePatientHasFiveTabsOpen() throws Exception {
        chat = new ChatApi(mockMvc);
        room = chat.careRoom(patient, practitioner);
        practitionerLive = connect(practitioner);
        for (int number = 1; number <= 5; number++) {
            tabs.add(connect(patient));
        }
    }

    @AfterEach
    void everybodyLeaves() {
        tabs.forEach(LiveClient::close);
        practitionerLive.close();
    }

    @Test
    void theSixthConnectionEndsTheOldestOfTheSameLogin() throws Exception {
        tabs.add(connect(patient));

        assertThat(tabs.removeFirst().end().getCode()).isEqualTo(OPENED_ELSEWHERE);

        assertThatAllHear("Hello");
    }

    @Test
    void whoeverClosesATabHasRoomForAnother() throws Exception {
        tabs.remove(2).close();
        // Here the connection ends at once, but the service hears of it a moment later
        await().until(() -> redis.opsForZSet().size("chat-presence:" + patient.patientId()) == 4);

        tabs.add(connect(patient));

        assertThatAllHear("Hello");
    }

    private void assertThatAllHear(String text) throws Exception {
        List<Frames> seen = new ArrayList<>();
        seen.add(practitionerLive.subscribe("/topic/rooms." + room));
        for (LiveClient tab : tabs) {
            seen.add(tab.subscribe("/topic/rooms." + room));
        }

        chat.write(practitioner, room, text);

        assertThat(seen).hasSize(6);
        for (Frames frames : seen) {
            assertThat(frames.next("message").path("message").path("body").asString())
                    .isEqualTo(text);
        }
    }

    private LiveClient connect(Caller caller) throws Exception {
        return LiveClient.connect(port, chat.ticket(caller));
    }
}
