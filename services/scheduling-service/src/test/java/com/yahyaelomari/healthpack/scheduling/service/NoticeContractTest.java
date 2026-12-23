package com.yahyaelomari.healthpack.scheduling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.outbox.Outbox;
import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.domain.Specialty;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

/** notification-service reads the same example in its own test, so the two can't drift apart. */
class NoticeContractTest {

    private final JsonMapper json = JsonMapper.shared();

    @Test
    void aBookingSaysExactlyWhatNotificationServiceExpects() throws IOException {
        UUID practitionerId = UUID.randomUUID();
        Instant start = Instant.parse("2099-01-05T09:00:00Z");
        Appointment appointment = Appointment.builder()
                .practitionerId(practitionerId)
                .patientId(UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001"))
                .slotStart(start)
                .slotEnd(start.plus(Duration.ofMinutes(30)))
                .reason("a private reason")
                .build();
        ReflectionTestUtils.setField(appointment, "id", UUID.fromString("dddddddd-0000-4000-8000-000000000007"));
        PractitionerRepository practitioners = mock(PractitionerRepository.class);
        when(practitioners.findById(practitionerId))
                .thenReturn(Optional.of(new Practitioner("1234567890", "Dr. Jamie Doe", Specialty.values()[0])));
        Outbox outbox = mock(Outbox.class);

        new PatientNotices(outbox, practitioners, Clock.system(ZoneId.of("Europe/Paris"))).booked(appointment);

        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(outbox).add(eq("notify.send"), eq("appointment-booked"), sent.capture());
        assertThat(json.readTree(json.writeValueAsString(sent.getValue())))
                .isEqualTo(json.readTree(new ClassPathResource("messages/notify-send.json").getInputStream()));
    }
}
