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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** notification-service and document-service read the same examples in their own tests, so nobody drifts apart. */
class NoticeContractTest {

    private final JsonMapper json = JsonMapper.shared();

    private final PractitionerRepository practitioners = mock(PractitionerRepository.class);
    private final Outbox outbox = mock(Outbox.class);
    private final Clock clinicClock = Clock.system(ZoneId.of("Europe/Paris"));

    @Test
    void aBookingSaysExactlyWhatNotificationServiceExpects() throws IOException {
        new PatientNotices(outbox, practitioners, clinicClock).booked(appointment(0));

        assertThat(sentTo("notify.send", "appointment-booked")).isEqualTo(example("notify-send.json"));
    }

    @Test
    void aConfirmationSaysExactlyWhatDocumentServiceExpects() throws IOException {
        new ConfirmationPdf(outbox, practitioners, clinicClock).request(appointment(1));

        assertThat(sentTo("pdf.render", "appointment-confirmation")).isEqualTo(example("pdf-render.json"));
    }

    private Appointment appointment(long version) {
        UUID practitionerId = UUID.randomUUID();
        when(practitioners.findById(practitionerId))
                .thenReturn(Optional.of(new Practitioner("1234567890", "Dr. Jamie Doe", Specialty.values()[0])));
        Instant start = Instant.parse("2099-01-05T09:00:00Z");
        Appointment appointment = Appointment.builder()
                .practitionerId(practitionerId)
                .patientId(UUID.fromString("bbbbbbbb-0000-4000-8000-000000000001"))
                .slotStart(start)
                .slotEnd(start.plus(Duration.ofMinutes(30)))
                .reason("a private reason")
                .build();
        ReflectionTestUtils.setField(appointment, "id", UUID.fromString("dddddddd-0000-4000-8000-000000000007"));
        ReflectionTestUtils.setField(appointment, "version", version);
        return appointment;
    }

    private JsonNode sentTo(String queue, String type) {
        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(outbox).add(eq(queue), eq(type), sent.capture());
        return json.readTree(json.writeValueAsString(sent.getValue()));
    }

    private JsonNode example(String file) throws IOException {
        return json.readTree(new ClassPathResource("messages/" + file).getInputStream());
    }
}
