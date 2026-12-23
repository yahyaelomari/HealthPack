package com.yahyaelomari.healthpack.chat.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.chat.support.ChatApi;
import com.yahyaelomari.healthpack.chat.support.LiveClient;
import com.yahyaelomari.healthpack.chat.support.LiveClient.Frames;
import com.yahyaelomari.healthpack.chat.support.OtherServices;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;

/** Two copies of the service, with one database, one Redis and one RabbitMQ. Nobody notices which one they are on. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class TwoCopiesTest extends AbstractIntegrationTest {

    private static ConfigurableApplicationContext secondCopy;

    private final Caller patient = OtherServices.patient();
    private final Caller practitioner = OtherServices.practitioner();

    @LocalServerPort
    private int firstPort;

    @Autowired
    private MockMvc mockMvc;

    private ChatApi chat;
    private UUID room;
    private int secondPort;

    @BeforeAll
    static void anotherCopyRuns() {
        secondCopy = startCopy(Map.of());
    }

    @AfterAll
    static void itStops() {
        secondCopy.close();
    }

    @BeforeEach
    void theyHaveARoom() throws Exception {
        secondPort = portOf(secondCopy);
        chat = new ChatApi(mockMvc);
        room = chat.careRoom(patient, practitioner);
    }

    @Test
    void theyWriteToEachOtherFromTwoCopies() throws Exception {
        try (LiveClient patientLive = LiveClient.connect(firstPort, chat.ticket(patient));
                LiveClient practitionerLive = LiveClient.connect(secondPort, chat.ticket(practitioner))) {
            Frames patientSees = patientLive.subscribe("/topic/rooms." + room);
            Frames practitionerSees = practitionerLive.subscribe("/topic/rooms." + room);

            patientLive.send("/app/rooms." + room + ".message", message("Hello"));
            assertThat(bodyOf(practitionerSees.next("message"))).isEqualTo("Hello");

            practitionerLive.send("/app/rooms." + room + ".message", message("Good morning"));
            patientSees.next("message");
            assertThat(bodyOf(patientSees.next("message"))).isEqualTo("Good morning");
        }
    }

    @Test
    void whoeverIsOnTheOtherCopyIsThereToo() throws Exception {
        try (LiveClient patientLive = LiveClient.connect(firstPort, chat.ticket(patient))) {
            Frames patientSees = patientLive.subscribe("/topic/rooms." + room);

            LiveClient practitionerLive = LiveClient.connect(secondPort, chat.ticket(practitioner));
            JsonNode came = nextOf(patientSees, "PRACTITIONER");
            assertThat(came.path("online").asBoolean()).isTrue();
            chat.rooms(patient).andExpect(jsonPath("$.content[0].online").value(true));

            practitionerLive.close();
            assertThat(nextOf(patientSees, "PRACTITIONER").path("online").asBoolean())
                    .isFalse();
        }
    }

    @Test
    void aTicketUsedOnOneCopyIsUsedOnBoth() throws Exception {
        String ticket = chat.ticket(patient);
        LiveClient.connect(secondPort, ticket).close();

        assertThatThrownBy(() -> LiveClient.connect(firstPort, ticket)).hasMessageContaining("401");
    }

    private static JsonNode nextOf(Frames frames, String side) throws InterruptedException {
        JsonNode frame = frames.next("presence");
        while (!side.equals(frame.path("side").asString())) {
            frame = frames.next("presence");
        }
        return frame;
    }

    private static String bodyOf(JsonNode frame) {
        return frame.path("message").path("body").asString();
    }

    private static String message(String body) {
        return "{\"body\": \"" + body + "\", \"clientId\": \"" + UUID.randomUUID() + "\"}";
    }
}
