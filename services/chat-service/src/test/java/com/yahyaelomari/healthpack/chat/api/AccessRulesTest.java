package com.yahyaelomari.healthpack.chat.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.chat.config.SecurityConfig;
import com.yahyaelomari.healthpack.chat.grpc.CallerLookup;
import com.yahyaelomari.healthpack.chat.live.Tickets;
import com.yahyaelomari.healthpack.chat.service.MessageService;
import com.yahyaelomari.healthpack.chat.service.RoomService;
import com.yahyaelomari.healthpack.common.security.KeycloakRealmRoleConverter;
import jakarta.servlet.ServletException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Who gets past the filter chain. The services are mocks, so any answer but a 401 or 403 means the caller was let in.
 * Whose rooms somebody may open is in RoomApiTest and MessageApiTest.
 */
@WebMvcTest(ChatController.class)
@Import(SecurityConfig.class)
class AccessRulesTest {

    private static final String ID = "11111111-1111-4111-8111-111111111111";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CallerLookup callers;

    @MockitoBean
    private RoomService rooms;

    @MockitoBean
    private MessageService messages;

    @MockitoBean
    private Tickets tickets;

    @ParameterizedTest(name = "{0} {1}: patient {2}, practitioner {3}")
    @CsvSource(textBlock = """
            GET,  /api/v1/chat/rooms,               true,  true
            POST, /api/v1/chat/rooms,               true,  true
            POST, /api/v1/chat/rooms/{id}/close,    false, true
            GET,  /api/v1/chat/rooms/{id}/messages, true,  true
            POST, /api/v1/chat/rooms/{id}/messages, true,  true
            POST, /api/v1/chat/rooms/{id}/read,     true,  true
            POST, /api/v1/chat/tickets,             true,  true
            GET,  /api/v1/not-a-thing,              false, false
            """)
    void onlyTheTwoWhoWriteGetIn(String method, String path, boolean patient, boolean practitioner) throws Exception {
        assertThat(letsIn(method, path, "PATIENT")).as("PATIENT").isEqualTo(patient);
        assertThat(letsIn(method, path, "PRACTITIONER")).as("PRACTITIONER").isEqualTo(practitioner);
        for (String other : List.of("ADMIN", "LAB", "PHARMACIST", "SERVICE")) {
            assertThat(letsIn(method, path, other)).as(other).isFalse();
        }
        assertThat(mockMvc.perform(request(HttpMethod.valueOf(method), path.replace("{id}", ID)))
                        .andReturn()
                        .getResponse()
                        .getStatus())
                .as("no token")
                .isIn(401, 403);
    }

    @Test
    void noTokenIsA401() throws Exception {
        mockMvc.perform(request(HttpMethod.GET, "/api/v1/chat/rooms")).andExpect(status().isUnauthorized());
    }

    // The role travels as Keycloak sends it, so the converter from healthpack-common is part of what is tested.
    private boolean letsIn(String method, String path, String role) throws Exception {
        try {
            int status = mockMvc.perform(request(HttpMethod.valueOf(method), path.replace("{id}", ID))
                            .with(jwt().jwt(token -> token.claim("realm_access", Map.of("roles", List.of(role))))
                                    .authorities(new KeycloakRealmRoleConverter())))
                    .andReturn()
                    .getResponse()
                    .getStatus();
            return status != 401 && status != 403;
        } catch (ServletException reachedTheController) {
            return true;
        }
    }
}
