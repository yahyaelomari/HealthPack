package com.yahyaelomari.healthpack.chat.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.chat.support.ChatApi;
import com.yahyaelomari.healthpack.chat.support.LiveClient;
import com.yahyaelomari.healthpack.chat.support.OtherServices;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

/** A connection has no token that runs out, so it has an end of its own. Here after 3 seconds and not 30 minutes. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = "healthpack.chat.longest-connection=3s")
@AutoConfigureMockMvc
@DirtiesContext
class LongestConnectionTest extends AbstractIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void aConnectionEndsAndANewTicketOpensTheNext() throws Exception {
        Caller patient = OtherServices.patient();
        Caller practitioner = OtherServices.practitioner();
        ChatApi chat = new ChatApi(mockMvc);
        chat.careRoom(patient, practitioner);
        LiveClient first = LiveClient.connect(port, chat.ticket(patient));
        chat.rooms(practitioner).andExpect(jsonPath("$.content[0].online").value(true));

        assertThat(first.end()).isEqualTo(LiveConnections.TIME_IS_UP);

        Awaitility.await()
                .untilAsserted(() -> chat.rooms(practitioner)
                        .andExpect(jsonPath("$.content[0].online").value(false)));
        LiveClient.connect(port, chat.ticket(patient)).close();
    }
}
