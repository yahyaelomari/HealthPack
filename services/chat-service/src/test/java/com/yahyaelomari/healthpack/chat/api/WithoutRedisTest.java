package com.yahyaelomari.healthpack.chat.api;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.chat.support.ChatApi;
import com.yahyaelomari.healthpack.chat.support.OtherServices;
import com.yahyaelomari.healthpack.chat.support.RedisDown;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

/** Redis is down: people still write to each other, and only what needs it is missing. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(RedisDown.class)
@DirtiesContext
class WithoutRedisTest extends AbstractIntegrationTest {

    private final Caller patient = OtherServices.patient();
    private final Caller practitioner = OtherServices.practitioner();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void messagesStillArriveAndNobodyKnowsWhoIsConnected() throws Exception {
        ChatApi chat = new ChatApi(mockMvc);
        UUID room = chat.careRoom(patient, practitioner);

        chat.write(patient, room, "Hello");

        chat.history(practitioner, room, "")
                .andExpect(jsonPath("$.messages[*].body").value(contains("Hello")));
        chat.rooms(practitioner)
                .andExpect(jsonPath("$.content[0].unread").value(1))
                .andExpect(jsonPath("$.content[0].online").value(nullValue()));
        // Perhaps they were connected. A notice too many is better than a message nobody hears about
        jdbc.sql("SELECT 1 FROM outbox_message WHERE data ->> 'recipientId' = :practitioner")
                .param("practitioner", practitioner.practitionerId().toString())
                .query(Integer.class)
                .single();
    }

    @Test
    void noLiveConnectionIsOpened() throws Exception {
        new ChatApi(mockMvc).askForTicket(patient).andExpect(status().isServiceUnavailable());
        mockMvc.perform(get("/ws/chat?ticket=anything").header("Upgrade", "websocket"))
                .andExpect(status().isServiceUnavailable());
    }
}
