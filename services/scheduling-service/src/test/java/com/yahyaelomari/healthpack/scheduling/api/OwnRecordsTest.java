package com.yahyaelomari.healthpack.scheduling.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.yahyaelomari.healthpack.common.security.NotYourRecordException;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import com.yahyaelomari.healthpack.scheduling.api.dto.AppointmentResponse;
import com.yahyaelomari.healthpack.scheduling.domain.AppointmentStatus;
import com.yahyaelomari.healthpack.scheduling.service.AppointmentService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** What a patient gets when an appointment, or the patient it is for, is not theirs. */
@WebMvcTest(AppointmentController.class)
@AutoConfigureMockMvc(addFilters = false)
class OwnRecordsTest {

    private static final UUID SOMEONE_ELSE = UUID.randomUUID();
    private static final UUID THEIR_APPOINTMENT = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AppointmentService appointmentService;

    @MockitoBean
    private PatientAccess patientAccess;

    @BeforeEach
    void theAppointmentIsSomeoneElses() {
        when(appointmentService.findById(THEIR_APPOINTMENT)).thenReturn(appointmentOf(SOMEONE_ELSE));
        when(patientAccess.allows(SOMEONE_ELSE, Roles.PRACTITIONER, Roles.ADMIN)).thenReturn(false);
        doThrow(new NotYourRecordException()).when(patientAccess).check(SOMEONE_ELSE, Roles.PRACTITIONER, Roles.ADMIN);
    }

    @Test
    void aPatientReadsAndCancelsTheirOwnAppointment() throws Exception {
        UUID me = UUID.randomUUID();
        UUID mine = UUID.randomUUID();
        when(appointmentService.findById(mine)).thenReturn(appointmentOf(me));
        when(patientAccess.allows(me, Roles.PRACTITIONER, Roles.ADMIN)).thenReturn(true);
        when(appointmentService.cancel(mine, "feeling better")).thenReturn(appointmentOf(me));

        mockMvc.perform(get("/api/v1/appointments/{id}", mine))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.patientId").value(me.toString()));
        mockMvc.perform(post("/api/v1/appointments/{id}/cancel", mine)
                        .contentType("application/json")
                        .content("{\"reason\": \"feeling better\"}"))
                .andExpect(status().isOk());

        verify(appointmentService).cancel(mine, "feeling better");
    }

    @Test
    void theirAppointmentLooksLikeOneThatDoesNotExist() throws Exception {
        mockMvc.perform(get("/api/v1/appointments/{id}", THEIR_APPOINTMENT))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No appointment found with id " + THEIR_APPOINTMENT));
    }

    @Test
    void theirAppointmentCannotBeCancelledOrMoved() throws Exception {
        mockMvc.perform(post("/api/v1/appointments/{id}/cancel", THEIR_APPOINTMENT)
                        .contentType("application/json")
                        .content("{\"reason\": \"mischief\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/appointments/{id}/reschedule", THEIR_APPOINTMENT)
                        .header("If-Match", 0)
                        .contentType("application/json")
                        .content("{\"slotStart\": \"2099-01-01T10:00:00Z\", \"slotEnd\": \"2099-01-01T10:30:00Z\"}"))
                .andExpect(status().isNotFound());

        verify(appointmentService, never()).cancel(any(), any());
        verify(appointmentService, never()).reschedule(any(), any(), anyLong());
    }

    @Test
    void theirAppointmentsCannotBeListed() throws Exception {
        mockMvc.perform(get("/api/v1/appointments").param("patientId", SOMEONE_ELSE.toString()))
                .andExpect(status().isForbidden());
        verifyNoInteractions(appointmentService);
    }

    @Test
    void nobodyBooksForSomeoneElse() throws Exception {
        mockMvc.perform(post("/api/v1/appointments")
                        .contentType("application/json")
                        .content("""
                                {
                                  "practitionerId": "%s",
                                  "patientId": "%s",
                                  "slotStart": "2099-01-01T10:00:00Z",
                                  "slotEnd": "2099-01-01T10:30:00Z"
                                }
                                """.formatted(UUID.randomUUID(), SOMEONE_ELSE)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(appointmentService);
    }

    private static AppointmentResponse appointmentOf(UUID patientId) {
        return new AppointmentResponse(
                THEIR_APPOINTMENT,
                UUID.randomUUID(),
                patientId,
                Instant.parse("2099-01-01T10:00:00Z"),
                Instant.parse("2099-01-01T10:30:00Z"),
                AppointmentStatus.REQUESTED,
                null,
                null,
                Instant.EPOCH,
                Instant.EPOCH,
                0);
    }
}
