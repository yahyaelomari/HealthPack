package com.yahyaelomari.healthpack.scheduling.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.proto.appointment.AppointmentLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentLookupServiceGrpc.AppointmentLookupServiceBlockingStub;
import com.yahyaelomari.healthpack.proto.appointment.AppointmentSummary;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetPractitionersRequest;
import com.yahyaelomari.healthpack.proto.appointment.BatchGetUpcomingAppointmentsRequest;
import com.yahyaelomari.healthpack.proto.appointment.HaveMetRequest;
import com.yahyaelomari.healthpack.proto.appointment.PatientAppointments;
import com.yahyaelomari.healthpack.proto.appointment.PractitionerSummary;
import com.yahyaelomari.healthpack.scheduling.domain.Appointment;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.domain.Specialty;
import com.yahyaelomari.healthpack.scheduling.repository.AppointmentRepository;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import com.yahyaelomari.healthpack.scheduling.support.AbstractIntegrationTest;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.grpc.client.interceptor.security.BearerTokenAuthenticationInterceptor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Asks as another service does, with a real database behind it. */
@SpringBootTest(
        properties = {
            "spring.autoconfigure.exclude=com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration",
            "spring.jpa.properties.hibernate.generate_statistics=true"
        })
@AutoConfigureTestGrpcTransport
class AppointmentGrpcServiceTest extends AbstractIntegrationTest {

    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    private final UUID patient = UUID.randomUUID();
    private Practitioner doctor;

    @Autowired
    private GrpcChannelFactory channels;

    @Autowired
    private AppointmentRepository appointments;

    @Autowired
    private PractitionerRepository practitioners;

    @Autowired
    private EntityManagerFactory entityManagers;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void somebodyToMeet() {
        doctor = newPractitioner("Dr. Jamie Doe", Specialty.CARDIOLOGY);
    }

    @AfterEach
    void leaveNothingBehind() {
        appointments.deleteAll();
        practitioners.deleteAll();
    }

    @Test
    void theNextAppointmentsComeSoonestFirst() {
        Appointment later = book(patient, Duration.ofDays(8), "Blood pressure");
        Appointment sooner = book(patient, Duration.ofDays(2), null);
        book(patient, Duration.ofDays(-3), "It is over");
        cancel(book(patient, Duration.ofDays(1), "Not needed any more"));

        PatientAppointments found = upcoming(0, patient).getFirst();

        assertThat(found.getAppointmentsList())
                .extracting(AppointmentSummary::getId)
                .containsExactly(sooner.getId().toString(), later.getId().toString());
        assertThat(found.getAppointments(0).hasReason()).isFalse();
        AppointmentSummary second = found.getAppointments(1);
        assertThat(second.getPractitionerId()).isEqualTo(doctor.getId().toString());
        assertThat(second.getReason()).isEqualTo("Blood pressure");
        assertThat(second.getStartsAt().getSeconds())
                .isEqualTo(NOW.plus(Duration.ofDays(8)).getEpochSecond());
        assertThat(second.getEndsAt().getSeconds() - second.getStartsAt().getSeconds())
                .isEqualTo(1800);
    }

    @Test
    void aConfirmedOneIsStillToComeAndACompletedOneIsNot() {
        Appointment confirmed = book(patient, Duration.ofDays(1), null);
        confirmed.confirm();
        appointments.saveAndFlush(confirmed);
        Appointment completed = book(patient, Duration.ofDays(2), null);
        completed.confirm();
        completed.complete();
        appointments.saveAndFlush(completed);

        assertThat(upcoming(0, patient).getFirst().getAppointmentsList())
                .extracting(AppointmentSummary::getId)
                .containsExactly(confirmed.getId().toString());
    }

    @Test
    void everyPatientOfTheRequestIsInTheAnswerWithTheirOwnAppointments() {
        UUID nobody = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        Appointment mine = book(patient, Duration.ofDays(1), null);
        Appointment theirs = book(other, Duration.ofDays(2), null);

        assertThat(upcoming(0, other, nobody, patient, other))
                .extracting(
                        PatientAppointments::getPatientId,
                        found -> found.getAppointmentsList().stream()
                                .map(AppointmentSummary::getId)
                                .toList())
                .containsExactly(
                        tuple(other.toString(), List.of(theirs.getId().toString())),
                        tuple(nobody.toString(), List.of()),
                        tuple(patient.toString(), List.of(mine.getId().toString())));
    }

    @Test
    void theLimitCountsForEachPatient() {
        UUID other = UUID.randomUUID();
        for (int day = 1; day <= 6; day++) {
            book(patient, Duration.ofDays(day), null);
            book(other, Duration.ofDays(day).plusHours(3), null);
        }

        assertThat(upcoming(2, patient, other))
                .extracting(PatientAppointments::getAppointmentsCount)
                .containsExactly(2, 2);
        assertThat(upcoming(0, patient, other))
                .extracting(PatientAppointments::getAppointmentsCount)
                .containsExactly(5, 5);
        assertThat(upcoming(20, patient))
                .extracting(PatientAppointments::getAppointmentsCount)
                .containsExactly(6);
    }

    @Test
    void aHundredPatientsCostAsManyQueriesAsOne() {
        UUID[] many = Stream.generate(UUID::randomUUID).limit(100).toArray(UUID[]::new);
        book(many[0], Duration.ofDays(1), null);
        book(many[99], Duration.ofDays(2), null);
        Statistics statistics = entityManagers.unwrap(SessionFactory.class).getStatistics();

        statistics.clear();
        upcoming(0, many[0]);
        assertThat(statistics.getPrepareStatementCount()).isOne();

        statistics.clear();
        assertThat(upcoming(0, many)).hasSize(100);
        assertThat(statistics.getPrepareStatementCount()).isOne();
    }

    @Test
    void theyHaveMetWhenAnAppointmentWasNotCancelled() {
        UUID other = UUID.randomUUID();
        book(patient, Duration.ofDays(-400), null);
        cancel(book(other, Duration.ofDays(1), null));

        assertThat(haveMet(patient, doctor.getId())).isTrue();
        assertThat(haveMet(other, doctor.getId())).isFalse();
        assertThat(haveMet(patient, UUID.randomUUID())).isFalse();

        book(other, Duration.ofDays(3), null);
        assertThat(haveMet(other, doctor.getId())).isTrue();
    }

    @Test
    void practitionersComeWithTheirNameAndSpecialtyAndUnknownOnesAreLeftOut() {
        Practitioner other = newPractitioner("Dr. Nora Winther", Specialty.GENERAL_PRACTICE);

        assertThat(practitioners(other.getId(), UUID.randomUUID(), doctor.getId(), other.getId()))
                .containsExactlyInAnyOrder(
                        PractitionerSummary.newBuilder()
                                .setId(doctor.getId().toString())
                                .setFullName("Dr. Jamie Doe")
                                .setSpecialty("CARDIOLOGY")
                                .build(),
                        PractitionerSummary.newBuilder()
                                .setId(other.getId().toString())
                                .setFullName("Dr. Nora Winther")
                                .setSpecialty("GENERAL_PRACTICE")
                                .build());
    }

    @Test
    void nobodyAskedForMeansNothingFound() {
        assertThat(upcoming(0)).isEmpty();
        assertThat(practitioners()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 21})
    void aLimitOutOfRangeIsRefused(int limit) {
        assertRefused(() -> upcoming(limit, patient), Status.Code.INVALID_ARGUMENT);
    }

    @Test
    void somethingElseThanAnIdAndTooManyOfThemAreRefused() {
        AppointmentLookupServiceBlockingStub service = stubAs("SERVICE");
        List<String> tooMany = Collections.nCopies(101, UUID.randomUUID().toString());
        String id = patient.toString();

        assertRefused(
                () -> service.batchGetUpcomingAppointments(BatchGetUpcomingAppointmentsRequest.newBuilder()
                        .addPatientIds("42")
                        .build()),
                Status.Code.INVALID_ARGUMENT);
        assertRefused(
                () -> service.batchGetUpcomingAppointments(BatchGetUpcomingAppointmentsRequest.newBuilder()
                        .addAllPatientIds(tooMany)
                        .build()),
                Status.Code.INVALID_ARGUMENT);
        assertRefused(
                () -> service.batchGetPractitioners(BatchGetPractitionersRequest.newBuilder()
                        .addAllIds(tooMany)
                        .build()),
                Status.Code.INVALID_ARGUMENT);
        assertRefused(
                () -> service.haveMet(
                        HaveMetRequest.newBuilder().setPatientId(id).build()),
                Status.Code.INVALID_ARGUMENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "PRACTITIONER", "ADMIN"})
    void aPersonIsRefused(String role) {
        AppointmentLookupServiceBlockingStub person = stubAs(role);

        assertRefused(() -> person.haveMet(HaveMetRequest.getDefaultInstance()), Status.Code.PERMISSION_DENIED);
        assertRefused(
                () -> person.batchGetUpcomingAppointments(BatchGetUpcomingAppointmentsRequest.getDefaultInstance()),
                Status.Code.PERMISSION_DENIED);
        assertRefused(
                () -> person.batchGetPractitioners(BatchGetPractitionersRequest.getDefaultInstance()),
                Status.Code.PERMISSION_DENIED);
    }

    private static void assertRefused(ThrowingCallable call, Status.Code expected) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        e -> assertThat(e.getStatus().getCode()).isEqualTo(expected));
    }

    private List<PatientAppointments> upcoming(int limit, UUID... patients) {
        return stubAs("SERVICE")
                .batchGetUpcomingAppointments(BatchGetUpcomingAppointmentsRequest.newBuilder()
                        .addAllPatientIds(texts(patients))
                        .setLimit(limit)
                        .build())
                .getPatientsList();
    }

    private List<PractitionerSummary> practitioners(UUID... ids) {
        return stubAs("SERVICE")
                .batchGetPractitioners(BatchGetPractitionersRequest.newBuilder()
                        .addAllIds(texts(ids))
                        .build())
                .getPractitionersList();
    }

    private boolean haveMet(UUID patientId, UUID practitionerId) {
        return stubAs("SERVICE")
                .haveMet(HaveMetRequest.newBuilder()
                        .setPatientId(patientId.toString())
                        .setPractitionerId(practitionerId.toString())
                        .build())
                .getMet();
    }

    private AppointmentLookupServiceBlockingStub stubAs(String role) {
        when(jwtDecoder.decode(role))
                .thenReturn(Jwt.withTokenValue(role)
                        .header("alg", "none")
                        .subject(role)
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .build());
        return AppointmentLookupServiceGrpc.newBlockingStub(channels.createChannel("scheduling"))
                .withInterceptors(new BearerTokenAuthenticationInterceptor(role))
                .withDeadlineAfter(10, TimeUnit.SECONDS);
    }

    private Appointment book(UUID patientId, Duration fromNow, String reason) {
        Instant start = NOW.plus(fromNow);
        return appointments.saveAndFlush(Appointment.builder()
                .practitionerId(doctor.getId())
                .patientId(patientId)
                .slotStart(start)
                .slotEnd(start.plusSeconds(1800))
                .reason(reason)
                .build());
    }

    private void cancel(Appointment appointment) {
        appointment.cancel("Something came up");
        appointments.saveAndFlush(appointment);
    }

    private Practitioner newPractitioner(String name, Specialty specialty) {
        return practitioners.save(new Practitioner(UUID.randomUUID().toString().substring(0, 10), name, specialty));
    }

    private static List<String> texts(UUID... ids) {
        return Stream.of(ids).map(UUID::toString).toList();
    }
}
