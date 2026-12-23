package com.yahyaelomari.healthpack.notification.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import com.yahyaelomari.healthpack.notification.event.SendNotification;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;

/** Two copies at the same moment: neither sees the other yet, and the database refuses the second. */
class NotificationIntakeTest {

    private final NotificationRequestRepository requests = mock(NotificationRequestRepository.class);
    private final NotificationIntake intake = new NotificationIntake(requests, Clock.systemUTC());

    @ParameterizedTest
    @CsvSource({
        "violates unique constraint \"uk_notification_request_dedupe_key\", AlreadyAcceptedException",
        "value too long for type character varying(200),                    DataIntegrityViolationException",
    })
    void onlyTheDedupeConstraintMeansItWasAlreadyAccepted(String databaseSays, String thrown) {
        when(requests.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("refused", new RuntimeException(databaseSays)));
        SendNotification command = new SendNotification(
                "appointment-booked:1",
                RecipientType.PATIENT,
                UUID.randomUUID(),
                NotificationTemplate.APPOINTMENT_BOOKED,
                Priority.ROUTINE,
                Map.of("practitioner", "Dr. Jamie Doe", "startsAt", "2099-01-05T09:00:00Z", "timeZone", "UTC"),
                null);

        assertThatThrownBy(() -> intake.accept(command))
                .extracting(e -> e.getClass().getSimpleName())
                .isEqualTo(thrown);
    }
}
