package com.yahyaelomari.healthpack.scheduling.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.scheduling.api.dto.SlotHoldResponse;
import com.yahyaelomari.healthpack.scheduling.exception.SlotHeldException;
import com.yahyaelomari.healthpack.scheduling.hold.SlotHoldService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// Who may call these is AccessRulesTest's subject
@WebMvcTest(SlotHoldController.class)
@AutoConfigureMockMvc(addFilters = false)
class SlotHoldControllerTest {

    private static final UUID PRACTITIONER = UUID.randomUUID();
    private static final String TEN = """
            {"practitionerId":"%s","slotStart":"2099-01-05T10:00:00Z","slotEnd":"2099-01-05T10:30:00Z"}""".formatted(PRACTITIONER);

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SlotHoldService slotHoldService;

    @Test
    void theHoldBelongsToTheLoginInTheToken() throws Exception {
        when(slotHoldService.hold(any(), eq("me")))
                .thenReturn(new SlotHoldResponse(
                        PRACTITIONER,
                        Instant.parse("2099-01-05T10:00:00Z"),
                        Instant.parse("2099-01-05T10:30:00Z"),
                        Instant.parse("2099-01-05T08:02:00Z")));

        mockMvc.perform(as("me", "/api/v1/slots/hold", TEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresAt").value("2099-01-05T08:02:00Z"));
    }

    @Test
    void aSlotSomeoneElseHoldsIsA409() throws Exception {
        when(slotHoldService.hold(any(), eq("me"))).thenThrow(new SlotHeldException());

        mockMvc.perform(as("me", "/api/v1/slots/hold", TEN)).andExpect(status().isConflict());
    }

    @Test
    void aSlotCanBeGivenBack() throws Exception {
        mockMvc.perform(as("me", "/api/v1/slots/release", TEN)).andExpect(status().isNoContent());

        verify(slotHoldService).release(any(), eq("me"));
    }

    @Test
    void aRequestWithoutASlotIsA400() throws Exception {
        mockMvc.perform(as("me", "/api/v1/slots/hold", "{}")).andExpect(status().isBadRequest());

        verifyNoInteractions(slotHoldService);
    }

    private static MockHttpServletRequestBuilder as(String login, String path, String body) {
        return post(path)
                .principal(() -> login)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }
}
