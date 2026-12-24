package com.yahyaelomari.healthpack.scheduling.api;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.scheduling.api.dto.AppointmentResponse;
import com.yahyaelomari.healthpack.scheduling.domain.AppointmentStatus;
import com.yahyaelomari.healthpack.scheduling.service.AppointmentService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// Who may call this is AccessRulesTest's subject, and what counts as a day is AppointmentListsTest's
@WebMvcTest(PractitionerDayController.class)
@AutoConfigureMockMvc(addFilters = false)
class PractitionerDayControllerTest {

    private static final UUID PRACTITIONER = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AppointmentService appointmentService;

    @Test
    void aWholeDayFitsOnOnePageAndStartsWithTheFirstAppointment() throws Exception {
        UUID id = UUID.randomUUID();
        PageRequest inOrder = PageRequest.of(0, 50, Sort.by("slotStart", "id"));
        when(appointmentService.findByPractitionerAndDay(PRACTITIONER, LocalDate.of(2099, 1, 5), inOrder))
                .thenReturn(new PageImpl<>(List.of(appointment(id)), inOrder, 1));

        mockMvc.perform(get("/api/v1/practitioners/{id}/appointments?date=2099-01-05", PRACTITIONER))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(id.toString()))
                .andExpect(jsonPath("$.page.size").value(50))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?date=today", "?date=2099-01-05&size=100000"})
    void aRequestWithoutAUsableDayOrPageIsA400(String query) throws Exception {
        mockMvc.perform(get("/api/v1/practitioners/{id}/appointments" + query, PRACTITIONER))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(appointmentService);
    }

    private static AppointmentResponse appointment(UUID id) {
        return new AppointmentResponse(
                id,
                PRACTITIONER,
                UUID.randomUUID(),
                Instant.parse("2099-01-05T09:00:00Z"),
                Instant.parse("2099-01-05T09:30:00Z"),
                AppointmentStatus.REQUESTED,
                null,
                null,
                Instant.EPOCH,
                Instant.EPOCH,
                0);
    }
}
