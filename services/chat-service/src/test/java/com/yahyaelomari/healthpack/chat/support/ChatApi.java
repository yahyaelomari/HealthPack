package com.yahyaelomari.healthpack.chat.support;

import static com.yahyaelomari.healthpack.chat.support.AsCaller.as;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.yahyaelomari.healthpack.chat.domain.Caller;
import java.util.UUID;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

/** What the web app does over REST. */
public final class ChatApi {

    private static final String ROOMS = "/api/v1/chat/rooms";

    private final MockMvc mockMvc;
    private final JsonMapper json = new JsonMapper();

    public ChatApi(MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    /** @return the ID of a new room of two people who have an appointment */
    public UUID careRoom(Caller patient, Caller practitioner) throws Exception {
        OtherServices.meet(patient, practitioner);
        return newRoom(patient, "{\"practitionerId\": \"" + practitioner.practitionerId() + "\"}");
    }

    public UUID assistantRoom(Caller patient) throws Exception {
        return newRoom(patient, "{\"assistant\": true}");
    }

    private UUID newRoom(Caller caller, String body) throws Exception {
        return idIn(mockMvc.perform(as(caller, post(ROOMS), body)).andExpect(status().isCreated()));
    }

    public ResultActions send(Caller caller, UUID room, String body, UUID clientId) throws Exception {
        return mockMvc.perform(as(
                caller,
                post(ROOMS + "/{id}/messages", room),
                json.writeValueAsString(
                        json.createObjectNode().put("body", body).put("clientId", clientId.toString()))));
    }

    /** @return the ID of the new message */
    public UUID write(Caller caller, UUID room, String body) throws Exception {
        return idIn(send(caller, room, body, UUID.randomUUID()).andExpect(status().isCreated()));
    }

    public ResultActions history(Caller caller, UUID room, String query) throws Exception {
        return mockMvc.perform(as(caller, get(ROOMS + "/" + room + "/messages" + query)));
    }

    public ResultActions rooms(Caller caller) throws Exception {
        return mockMvc.perform(as(caller, get(ROOMS)));
    }

    public ResultActions read(Caller caller, UUID room, UUID message) throws Exception {
        return mockMvc.perform(as(caller, post(ROOMS + "/{id}/read", room), "{\"messageId\": \"" + message + "\"}"));
    }

    public ResultActions close(Caller caller, UUID room) throws Exception {
        return mockMvc.perform(as(caller, post(ROOMS + "/{id}/close", room)));
    }

    public ResultActions askForTicket(Caller caller) throws Exception {
        return mockMvc.perform(as(caller, post("/api/v1/chat/tickets")));
    }

    public String ticket(Caller caller) throws Exception {
        return JsonPath.read(
                askForTicket(caller)
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse()
                        .getContentAsString(),
                "$.ticket");
    }

    private static UUID idIn(ResultActions answer) throws Exception {
        return UUID.fromString(JsonPath.read(answer.andReturn().getResponse().getContentAsString(), "$.id"));
    }
}
