package com.yahyaelomari.healthpack.scheduling.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.scheduling.domain.Slot;
import com.yahyaelomari.healthpack.scheduling.exception.OverlappingHoursException;
import com.yahyaelomari.healthpack.scheduling.exception.PractitionerNotFoundException;
import com.yahyaelomari.healthpack.scheduling.hold.SlotHoldService;
import com.yahyaelomari.healthpack.scheduling.service.AvailabilityService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// Who may call these is AccessRulesTest's subject
@WebMvcTest(AvailabilityController.class)
@AutoConfigureMockMvc(addFilters = false)
class AvailabilityControllerTest {

    private static final UUID ID = UUID.randomUUID();
    private static final String MONDAY_MORNING =
            "{\"hours\":[{\"day\":\"MONDAY\",\"from\":\"09:00\",\"to\":\"12:00\",\"slotMinutes\":30}]}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AvailabilityService availabilityService;

    @MockitoBean
    private SlotHoldService slotHoldService;

    @Test
    void aWeekOfSlotsIsListedWithoutThoseOthersHold() throws Exception {
        Slot nine = new Slot(Instant.parse("2099-01-05T09:00:00Z"), Instant.parse("2099-01-05T09:30:00Z"));
        Slot held = new Slot(Instant.parse("2099-01-05T09:30:00Z"), Instant.parse("2099-01-05T10:00:00Z"));
        when(availabilityService.findFreeSlots(ID, LocalDate.of(2099, 1, 5), 7)).thenReturn(List.of(nine, held));
        when(availabilityService.timeZone()).thenReturn(ZoneId.of("Europe/Paris"));
        when(slotHoldService.openTo("me", ID, List.of(nine, held))).thenReturn(List.of(nine));

        mockMvc.perform(get("/api/v1/practitioners/{id}/slots?from=2099-01-05", ID)
                        .principal(() -> "me"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"timeZone":"Europe/Paris",
                         "slots":[{"start":"2099-01-05T09:00:00Z","end":"2099-01-05T09:30:00Z"}]}"""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?from=tomorrow", "?from=2099-01-05&days=0", "?from=2099-01-05&days=32"})
    void aSearchWithoutAUsablePeriodIsA400(String query) throws Exception {
        mockMvc.perform(get("/api/v1/practitioners/{id}/slots" + query, ID).principal(() -> "me"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(availabilityService);
    }

    @Test
    void anUnknownPractitionerIsA404() throws Exception {
        when(availabilityService.findHours(ID)).thenThrow(new PractitionerNotFoundException(ID));

        mockMvc.perform(get("/api/v1/practitioners/{id}/availability", ID)).andExpect(status().isNotFound());
    }

    @Test
    void overlappingHoursAreA400WithAReason() throws Exception {
        when(availabilityService.replaceHours(eq(ID), any())).thenThrow(new OverlappingHoursException());

        mockMvc.perform(put("/api/v1/practitioners/{id}/availability", ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MONDAY_MORNING))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Two of these working hours overlap on the same day"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"hours\":[null]}",
                "{\"hours\":[{\"day\":\"MONDAY\",\"from\":\"12:00\",\"to\":\"09:00\",\"slotMinutes\":30}]}",
                "{\"hours\":[{\"day\":\"MONDAY\",\"from\":\"09:00\",\"to\":\"12:00\",\"slotMinutes\":1}]}",
                "{\"hours\":[{\"day\":\"SOMEDAY\",\"from\":\"09:00\",\"to\":\"12:00\",\"slotMinutes\":30}]}"
            })
    void hoursThatMakeNoSenseAreA400(String body) throws Exception {
        mockMvc.perform(put("/api/v1/practitioners/{id}/availability", ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(availabilityService);
    }
}
