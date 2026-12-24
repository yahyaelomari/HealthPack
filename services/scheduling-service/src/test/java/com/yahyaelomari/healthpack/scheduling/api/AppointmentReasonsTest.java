package com.yahyaelomari.healthpack.scheduling.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.scheduling.api.dto.AppointmentResponse;
import com.yahyaelomari.healthpack.scheduling.config.SecurityConfig;
import com.yahyaelomari.healthpack.scheduling.domain.AppointmentStatus;
import com.yahyaelomari.healthpack.scheduling.service.AppointmentService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** An administrator sees when somebody comes, and never why. GraphQL and gRPC have the same rule. */
@WebMvcTest({AppointmentController.class, PractitionerDayController.class})
@Import({SecurityConfig.class, PatientAccess.class})
class AppointmentReasonsTest {

    private static final UUID ID = UUID.randomUUID();
    private static final UUID PATIENT = UUID.randomUUID();
    private static final UUID PRACTITIONER = UUID.randomUUID();
    private static final String REASON = "a lump in the breast";
    private static final String CANCEL_REASON = "went to the hospital";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LinkedPatientLookup logins;

    @MockitoBean
    private AppointmentService appointments;

    @BeforeEach
    void anAppointmentWithBothReasons() {
        AppointmentResponse appointment = new AppointmentResponse(
                ID,
                PRACTITIONER,
                PATIENT,
                Instant.parse("2099-01-05T09:00:00Z"),
                Instant.parse("2099-01-05T09:30:00Z"),
                AppointmentStatus.CANCELLED,
                REASON,
                CANCEL_REASON,
                Instant.EPOCH,
                Instant.EPOCH,
                0);
        when(appointments.findById(ID)).thenReturn(appointment);
        when(appointments.findByPatientId(any(), any())).thenReturn(new PageImpl<>(List.of(appointment)));
        when(appointments.findByPractitionerAndDay(any(), any(), any()))
                .thenReturn(new PageImpl<>(List.of(appointment)));
        when(appointments.book(any(), any())).thenReturn(appointment);
        when(appointments.confirm(ID)).thenReturn(appointment);
        when(appointments.cancel(any(), any())).thenReturn(appointment);
        when(appointments.complete(ID)).thenReturn(appointment);
        when(appointments.reschedule(any(), any(), anyLong())).thenReturn(appointment);
    }

    static Stream<MockHttpServletRequestBuilder> whatAnswersWithAnAppointment() {
        String times = "\"slotStart\": \"2099-01-05T09:00:00Z\", \"slotEnd\": \"2099-01-05T09:30:00Z\"";
        String booking =
                "{\"practitionerId\": \"" + PRACTITIONER + "\", \"patientId\": \"" + PATIENT + "\", " + times + "}";
        return Stream.of(
                get("/api/v1/appointments/{id}", ID),
                get("/api/v1/appointments?patientId={id}", PATIENT),
                get("/api/v1/practitioners/{id}/appointments?date=2099-01-05", PRACTITIONER),
                post("/api/v1/appointments").contentType("application/json").content(booking),
                post("/api/v1/appointments/{id}/confirm", ID),
                post("/api/v1/appointments/{id}/cancel", ID)
                        .contentType("application/json")
                        .content("{\"reason\": \"" + CANCEL_REASON + "\"}"),
                post("/api/v1/appointments/{id}/complete", ID),
                put("/api/v1/appointments/{id}/reschedule", ID)
                        .header("If-Match", 0)
                        .contentType("application/json")
                        .content("{" + times + "}"));
    }

    @ParameterizedTest
    @MethodSource("whatAnswersWithAnAppointment")
    void anAdministratorNeverReadsThem(MockHttpServletRequestBuilder request) throws Exception {
        assertThat(answerTo(request, "ADMIN"))
                .contains(PATIENT.toString(), "2099-01-05T09:00:00Z")
                .doesNotContain(REASON, CANCEL_REASON);
    }

    @ParameterizedTest
    @MethodSource("whatAnswersWithAnAppointment")
    void aPractitionerReadsThemEvenWhenTheyAreAnAdministratorToo(MockHttpServletRequestBuilder request)
            throws Exception {
        assertThat(answerTo(request, "PRACTITIONER", "ADMIN")).contains(REASON, CANCEL_REASON);
    }

    @ParameterizedTest
    @MethodSource("thatAPatientMayAsk")
    void aPatientReadsTheirOwnEvenWhenTheyWorkHereAsAnAdministrator(MockHttpServletRequestBuilder request)
            throws Exception {
        when(logins.patientOf(any())).thenReturn(Optional.of(PATIENT));

        assertThat(answerTo(request, "PATIENT", "ADMIN")).contains(REASON, CANCEL_REASON);
    }

    static Stream<MockHttpServletRequestBuilder> thatAPatientMayAsk() {
        return Stream.of(get("/api/v1/appointments/{id}", ID), get("/api/v1/appointments?patientId={id}", PATIENT));
    }

    private String answerTo(MockHttpServletRequestBuilder request, String... roles) throws Exception {
        var answer = mockMvc.perform(request.with(jwt().authorities(Stream.of(roles)
                        .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                        .toArray(SimpleGrantedAuthority[]::new))))
                .andReturn()
                .getResponse();
        assertThat(answer.getStatus()).isBetween(200, 201);
        return answer.getContentAsString();
    }
}
