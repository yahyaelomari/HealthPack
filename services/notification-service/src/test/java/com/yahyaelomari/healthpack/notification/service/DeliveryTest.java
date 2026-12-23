package com.yahyaelomari.healthpack.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.notification.config.DeliveryProperties;
import com.yahyaelomari.healthpack.notification.domain.DeliveryAttempt;
import com.yahyaelomari.healthpack.notification.domain.NotificationPreference;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationStatus;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import com.yahyaelomari.healthpack.notification.exception.PatientServiceUnavailableException;
import com.yahyaelomari.healthpack.notification.grpc.Contact;
import com.yahyaelomari.healthpack.notification.grpc.PatientClient;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.test.util.ReflectionTestUtils;

/** What becomes of a message that is due at noon. */
class DeliveryTest {

    private static final Instant NOON = Instant.parse("2099-01-05T12:00:00Z");
    private static final UUID ID = UUID.randomUUID();
    private static final UUID PATIENT = UUID.randomUUID();
    private static final String ADDRESS = "pat@example.com";
    private static final Email EMAIL = new Email("subject", "text", "<p>html</p>");

    private final NotificationRequestRepository requests = mock(NotificationRequestRepository.class);
    private final PreferenceService preferences = mock(PreferenceService.class);
    private final PatientClient patients = mock(PatientClient.class);
    private final EmailWriter writer = mock(EmailWriter.class);
    private final EmailSender sender = mock(EmailSender.class);
    private final DeliveryRecorder recorder = mock(DeliveryRecorder.class);
    private final Delivery delivery = new Delivery(
            requests,
            preferences,
            patients,
            writer,
            sender,
            recorder,
            new DeliveryProperties(Duration.ofSeconds(2), List.of(Duration.ofMinutes(1), Duration.ofMinutes(5))),
            Clock.fixed(NOON, ZoneOffset.UTC));

    @BeforeEach
    void aPatientWhoWantsEmailAndHasAnAddress() {
        prefer(true, null, null);
        when(patients.contactOf(PATIENT)).thenReturn(Optional.of(new Contact(ADDRESS, false)));
        when(writer.write(any(), any())).thenReturn(EMAIL);
    }

    @Test
    void itIsSentAndTheAttemptIsRecorded() {
        NotificationRequest request = deliver(request(Priority.ROUTINE, null));

        verify(sender).send(ID, ADDRESS, EMAIL);
        assertThat(request.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(recordedFor(request).isSuccessful()).isTrue();
    }

    @Test
    void afterItsLastUsefulMomentItIsDropped() {
        NotificationRequest request = deliver(request(Priority.CRITICAL, NOON));

        assertDropped(request, NotificationStatus.EXPIRED);
    }

    @Test
    void someoneWhoSwitchedEmailOffGetsNone() {
        prefer(false, null, null);

        assertDropped(deliver(request(Priority.ROUTINE, null)), NotificationStatus.SUPPRESSED);
    }

    @Test
    void inTheQuietHoursItWaitsForTheirEnd() {
        prefer(true, LocalTime.of(11, 0), LocalTime.of(14, 0));

        NotificationRequest request = deliver(request(Priority.ROUTINE, null));

        assertDropped(request, NotificationStatus.PENDING);
        assertThat(request.getNextAttemptAt()).isEqualTo(Instant.parse("2099-01-05T14:00:00Z"));
        assertThat(request.getAttempts()).isZero();
    }

    @Test
    void aCriticalMessageIgnoresPreferencesAndQuietHours() {
        NotificationRequest request = deliver(request(Priority.CRITICAL, null));

        verifyNoInteractions(preferences);
        assertThat(request.getStatus()).isEqualTo(NotificationStatus.SENT);
    }

    @Test
    void nobodyWritesToAPatientWhoHasDied() {
        when(patients.contactOf(PATIENT)).thenReturn(Optional.of(new Contact(ADDRESS, true)));

        assertDropped(deliver(request(Priority.ROUTINE, null)), NotificationStatus.SUPPRESSED);
    }

    @ParameterizedTest(name = "found: {0}")
    @ValueSource(booleans = {true, false})
    void withoutAnAddressThereIsNothingToTryAgain(boolean found) {
        when(patients.contactOf(PATIENT)).thenReturn(found ? Optional.of(new Contact(null, false)) : Optional.empty());

        NotificationRequest request = deliver(request(Priority.ROUTINE, null));

        assertThat(request.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(recordedFor(request).getProblem()).isEqualTo("NoAddress");
        verifyNoInteractions(sender);
    }

    @Test
    void aFailureIsTriedAgainLaterAndLaterUntilItIsGivenUp() {
        // The answer of a mail server names the address, so only the kind of failure may be kept
        doThrow(new MailSendException("550 no mailbox " + ADDRESS)).when(sender).send(any(), any(), any());
        NotificationRequest request = request(Priority.ROUTINE, null);

        deliver(request);
        assertThat(request.getNextAttemptAt()).isEqualTo(NOON.plus(Duration.ofMinutes(1)));
        assertThat(recordedFor(request).getProblem()).isEqualTo("MailSendException");
        delivery.deliver(ID);
        assertThat(request.getNextAttemptAt()).isEqualTo(NOON.plus(Duration.ofMinutes(5)));
        assertThat(request.getStatus()).isEqualTo(NotificationStatus.PENDING);
        delivery.deliver(ID);

        assertThat(request.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(request.getAttempts()).isEqualTo(3);
        assertThatThrownBy(request::sent).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void whenPatientServiceIsDownItIsTriedAgain() {
        when(patients.contactOf(PATIENT)).thenThrow(new PatientServiceUnavailableException(null));

        NotificationRequest request = deliver(request(Priority.ROUTINE, null));

        assertThat(request.getStatus()).isEqualTo(NotificationStatus.PENDING);
        assertThat(request.getNextAttemptAt()).isAfter(NOON);
    }

    @Test
    void aPractitionerCannotBeReachedYet() {
        NotificationRequest request = request(Priority.ROUTINE, null);
        ReflectionTestUtils.setField(request, "recipientType", RecipientType.PRACTITIONER);

        assertThat(deliver(request).getStatus()).isEqualTo(NotificationStatus.FAILED);
        verifyNoInteractions(patients, sender);
    }

    private void prefer(boolean email, LocalTime quietStart, LocalTime quietEnd) {
        when(preferences.of(PATIENT))
                .thenReturn(new NotificationPreference(PATIENT, email, quietStart, quietEnd, ZoneId.of("UTC")));
    }

    private NotificationRequest deliver(NotificationRequest request) {
        when(requests.findById(ID)).thenReturn(Optional.of(request));
        delivery.deliver(ID);
        return request;
    }

    private void assertDropped(NotificationRequest request, NotificationStatus status) {
        assertThat(request.getStatus()).isEqualTo(status);
        verify(recorder).save(request);
        verify(recorder, never()).save(any(), any());
        verifyNoInteractions(sender);
    }

    private DeliveryAttempt recordedFor(NotificationRequest request) {
        ArgumentCaptor<DeliveryAttempt> attempt = ArgumentCaptor.forClass(DeliveryAttempt.class);
        verify(recorder).save(eq(request), attempt.capture());
        assertThat(attempt.getValue().getRequestId()).isEqualTo(ID);
        return attempt.getValue();
    }

    private static NotificationRequest request(Priority priority, Instant expiresAt) {
        NotificationRequest request = NotificationRequest.builder()
                .dedupeKey("appointment-booked:1")
                .recipientType(RecipientType.PATIENT)
                .recipientId(PATIENT)
                .template(NotificationTemplate.APPOINTMENT_BOOKED)
                .priority(priority)
                .acceptedAt(NOON)
                .expiresAt(expiresAt)
                .build();
        ReflectionTestUtils.setField(request, "id", ID);
        return request;
    }
}
