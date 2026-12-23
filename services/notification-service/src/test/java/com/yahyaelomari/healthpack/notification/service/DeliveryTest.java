package com.yahyaelomari.healthpack.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.notification.config.DeliveryProperties;
import com.yahyaelomari.healthpack.notification.domain.Channel;
import com.yahyaelomari.healthpack.notification.domain.NotificationPreference;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationStatus;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import com.yahyaelomari.healthpack.notification.exception.ChannelFailedException;
import com.yahyaelomari.healthpack.notification.exception.ContactUnavailableException;
import com.yahyaelomari.healthpack.notification.exception.NoAddressException;
import com.yahyaelomari.healthpack.notification.grpc.Contact;
import com.yahyaelomari.healthpack.notification.grpc.PatientClient;
import com.yahyaelomari.healthpack.notification.grpc.PractitionerClient;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailSendException;
import org.springframework.test.util.ReflectionTestUtils;

/** What becomes of a message that is due at noon. */
@ExtendWith(OutputCaptureExtension.class)
class DeliveryTest {

    private static final Instant NOON = Instant.parse("2099-01-05T12:00:00Z");
    private static final UUID ID = UUID.randomUUID();
    private static final UUID PATIENT = UUID.randomUUID();
    private static final Contact CONTACT = new Contact("pat@example.com", null, false);

    private final NotificationRequestRepository requests = mock(NotificationRequestRepository.class);
    private final PreferenceService preferences = mock(PreferenceService.class);
    private final PatientClient patients = mock(PatientClient.class);
    private final PractitionerClient practitioners = mock(PractitionerClient.class);
    private final ChannelSender email = mock(ChannelSender.class);
    private final ChannelSender push = mock(ChannelSender.class);
    private final DeliveryRecorder recorder = mock(DeliveryRecorder.class);
    private final Delivery delivery = new Delivery(
            requests,
            preferences,
            patients,
            practitioners,
            List.of(email, push),
            recorder,
            new DeliveryProperties(Duration.ofSeconds(2), List.of(Duration.ofMinutes(1), Duration.ofMinutes(5))),
            Clock.fixed(NOON, ZoneOffset.UTC));

    @BeforeEach
    void aPatientWhoWantsEmailAndHasNoBrowser() {
        when(email.channel()).thenReturn(Channel.EMAIL);
        when(push.channel()).thenReturn(Channel.PUSH);
        when(email.isWanted(any(), any())).thenReturn(true);
        preferQuiet(null, null);
        when(patients.contactOf(PATIENT)).thenReturn(Optional.of(CONTACT));
    }

    @Test
    void itIsSentAndTheAttemptIsRecorded() {
        NotificationRequest request = deliver(request(Priority.ROUTINE, null));

        verify(email).send(request, CONTACT);
        verify(push, never()).send(any(), any());
        verify(recorder).succeeded(ID, Channel.EMAIL);
        assertThat(request.getStatus()).isEqualTo(NotificationStatus.SENT);
    }

    @Test
    void afterItsLastUsefulMomentItIsDropped() {
        assertDropped(deliver(request(Priority.CRITICAL, NOON)), NotificationStatus.EXPIRED);
    }

    @Test
    void someoneWhoWantsNoChannelGetsNothing() {
        when(email.isWanted(any(), any())).thenReturn(false);

        assertDropped(deliver(request(Priority.ROUTINE, null)), NotificationStatus.SUPPRESSED);
    }

    @Test
    void inTheQuietHoursItWaitsForTheirEndUnlessItIsCritical() {
        preferQuiet(LocalTime.of(11, 0), LocalTime.of(14, 0));

        NotificationRequest routine = deliver(request(Priority.ROUTINE, null));

        assertDropped(routine, NotificationStatus.PENDING);
        assertThat(routine.getNextAttemptAt()).isEqualTo(Instant.parse("2099-01-05T14:00:00Z"));
        assertThat(routine.getAttempts()).isZero();
        assertThat(deliver(request(Priority.CRITICAL, null)).getStatus()).isEqualTo(NotificationStatus.SENT);
    }

    @Test
    void nobodyWritesToAPatientWhoHasDied() {
        when(patients.contactOf(PATIENT)).thenReturn(Optional.of(new Contact("pat@example.com", null, true)));

        assertDropped(deliver(request(Priority.ROUTINE, null)), NotificationStatus.SUPPRESSED);
    }

    @Test
    void withoutAnAddressThereIsNothingToTryAgain() {
        doThrow(new NoAddressException()).when(email).send(any(), any());

        NotificationRequest request = deliver(request(Priority.ROUTINE, null));

        assertThat(request.getStatus()).isEqualTo(NotificationStatus.FAILED);
        verify(recorder).failed(ID, Channel.EMAIL, "NoAddress");
    }

    @Test
    void oneChannelWithoutAnAddressDoesNotMatterWhenAnotherWorks() {
        when(push.isWanted(any(), any())).thenReturn(true);
        doThrow(new NoAddressException()).when(email).send(any(), any());

        assertThat(deliver(request(Priority.ROUTINE, null)).getStatus()).isEqualTo(NotificationStatus.SENT);
    }

    @Test
    void aFailureIsTriedAgainLaterAndLaterUntilItIsGivenUp() {
        // The answer of a mail server names the address, so only the kind of failure may be kept
        doThrow(new MailSendException("550 no mailbox pat@example.com"))
                .when(email)
                .send(any(), any());
        NotificationRequest request = deliver(request(Priority.ROUTINE, null));

        assertThat(request.getNextAttemptAt()).isEqualTo(NOON.plus(Duration.ofMinutes(1)));
        delivery.deliver(ID);
        assertThat(request.getNextAttemptAt()).isEqualTo(NOON.plus(Duration.ofMinutes(5)));
        assertThat(request.getStatus()).isEqualTo(NotificationStatus.PENDING);
        delivery.deliver(ID);

        assertThat(request.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(request.getAttempts()).isEqualTo(3);
        verify(recorder, times(3)).failed(ID, Channel.EMAIL, "MailSendException");
        assertThatThrownBy(request::sent).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void onlyTheChannelThatFailedIsTriedAgain() {
        when(push.isWanted(any(), any())).thenReturn(true);
        doThrow(new ChannelFailedException(500)).when(push).send(any(), any());
        NotificationRequest request = deliver(request(Priority.ROUTINE, null));
        assertThat(request.getStatus()).isEqualTo(NotificationStatus.PENDING);

        when(recorder.channelsThatWorked(ID)).thenReturn(Set.of(Channel.EMAIL));
        delivery.deliver(ID);
        delivery.deliver(ID);

        verify(email, times(1)).send(any(), any());
        verify(push, times(3)).send(any(), any());
        assertThat(request.getStatus()).as("the email arrived").isEqualTo(NotificationStatus.SENT);
    }

    @Test
    void whenPatientServiceIsDownItIsTriedAgainUntilItIsGivenUp() {
        when(patients.contactOf(PATIENT)).thenThrow(new ContactUnavailableException("patient-service", null));

        NotificationRequest request = deliver(request(Priority.ROUTINE, null));
        assertThat(request.getStatus()).isEqualTo(NotificationStatus.PENDING);
        assertThat(request.getNextAttemptAt()).isAfter(NOON);
        delivery.deliver(ID);
        delivery.deliver(ID);

        assertThat(request.getStatus()).isEqualTo(NotificationStatus.FAILED);
        verify(email, never()).send(any(), any());
    }

    @Test
    void aPersonWithoutAPatientRecordHasNoContact() {
        Contact nobody = new Contact(null, null, false);
        when(patients.contactOf(PATIENT)).thenReturn(Optional.empty());
        NotificationRequest unknown = deliver(request(Priority.ROUTINE, null));
        verify(email).send(unknown, nobody);
    }

    @Test
    void aPractitionerIsReachedAtTheirOwnAddress() {
        Contact work = new Contact("jamie.doe@clinic.example", null, false);
        when(practitioners.contactOf(PATIENT)).thenReturn(Optional.of(work));
        NotificationRequest request = request(Priority.CRITICAL, null);
        ReflectionTestUtils.setField(request, "recipientType", RecipientType.PRACTITIONER);

        deliver(request);

        verify(email).send(request, work);
        verify(patients, never()).contactOf(any());
    }

    @Test
    void aCriticalMessageThatReachesNobodyIsAnErrorInTheLog(CapturedOutput log) {
        doThrow(new NoAddressException()).when(email).send(any(), any());

        deliver(request(Priority.ROUTINE, null));
        assertThat(log).doesNotContain("reached nobody");
        deliver(request(Priority.CRITICAL, null));
        assertThat(log).contains("Critical notification " + ID + " reached nobody");
    }

    private void preferQuiet(LocalTime start, LocalTime end) {
        when(preferences.of(PATIENT))
                .thenReturn(new NotificationPreference(PATIENT, true, false, start, end, ZoneId.of("UTC")));
    }

    private NotificationRequest deliver(NotificationRequest request) {
        when(requests.findById(ID)).thenReturn(Optional.of(request));
        delivery.deliver(ID);
        return request;
    }

    private void assertDropped(NotificationRequest request, NotificationStatus status) {
        assertThat(request.getStatus()).isEqualTo(status);
        verify(recorder).save(request);
        verify(email, never()).send(any(), any());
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
