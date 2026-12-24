package com.yahyaelomari.healthpack.pharmacy.grpc;

import static com.yahyaelomari.healthpack.pharmacy.support.TestData.NITROGLYCERIN;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.SILDENAFIL;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.WARFARIN;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.prescription;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import com.yahyaelomari.healthpack.pharmacy.repository.PrescriptionRepository;
import com.yahyaelomari.healthpack.pharmacy.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.prescription.BatchGetCurrentPrescriptionsRequest;
import com.yahyaelomari.healthpack.proto.prescription.PatientPrescriptions;
import com.yahyaelomari.healthpack.proto.prescription.PrescriptionLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.prescription.PrescriptionLookupServiceGrpc.PrescriptionLookupServiceBlockingStub;
import com.yahyaelomari.healthpack.proto.prescription.PrescriptionSummary;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.persistence.EntityManagerFactory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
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

/** Asks as another service does, with a real database behind it. One supply lasts 30 days. */
@SpringBootTest(
        properties = {
            "spring.autoconfigure.exclude=com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration",
            "spring.jpa.properties.hibernate.generate_statistics=true"
        })
@AutoConfigureTestGrpcTransport
class PrescriptionGrpcServiceTest extends AbstractIntegrationTest {

    private static final Instant NOW = Instant.parse("2099-02-15T08:00:00Z");
    private static final Duration SUPPLY = Duration.ofDays(30);

    private final UUID patient = UUID.randomUUID();

    @Autowired
    private GrpcChannelFactory channels;

    @Autowired
    private PrescriptionRepository prescriptions;

    @Autowired
    private EntityManagerFactory entityManagers;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void itIsNow() {
        when(clock.instant()).thenReturn(NOW);
    }

    @AfterEach
    void leaveNothingBehind() {
        prescriptions.deleteAll();
    }

    @Test
    void whatNobodyFetchedYetHasNoEndOfSupply() {
        Prescription warfarin = prescriptions.save(prescription(patient, WARFARIN, 2));

        assertThat(ask(patient).getFirst().getPrescriptionsList())
                .containsExactly(PrescriptionSummary.newBuilder()
                        .setId(warfarin.getId().toString())
                        .setPractitionerId(warfarin.getPractitionerId().toString())
                        .setCode(WARFARIN.code())
                        .setDisplay(WARFARIN.display())
                        .setDosage("1 tablet each evening")
                        .setRefillsLeft(2)
                        .setIssuedAt(PrescriptionGrpcService.timestamp(warfarin.getIssuedAt()))
                        .build());
    }

    @Test
    void aCompletedOneCountsUntilItsSupplyIsUsedUp() {
        completed(NITROGLYCERIN, NOW.minus(SUPPLY).plusSeconds(1));
        completed(WARFARIN, NOW.minus(SUPPLY));

        List<PrescriptionSummary> found = ask(patient).getFirst().getPrescriptionsList();

        assertThat(found).extracting(PrescriptionSummary::getCode).containsExactly(NITROGLYCERIN.code());
        assertThat(found.getFirst().getRefillsLeft()).isZero();
        assertThat(found.getFirst().getSupplyUntil().getSeconds())
                .isEqualTo(NOW.plusSeconds(1).getEpochSecond());
    }

    @Test
    void anActiveOneCountsHoweverLongAgoItsSupplyEnded() {
        Prescription warfarin = prescription(patient, WARFARIN, 2);
        warfarin.dispense(NOW.minus(Duration.ofDays(200)));
        prescriptions.save(warfarin);

        assertThat(ask(patient).getFirst().getPrescriptions(0).getRefillsLeft()).isEqualTo(2);
    }

    @Test
    void aCancelledOneIsNoLongerTaken() {
        Prescription warfarin = prescription(patient, WARFARIN, 2);
        warfarin.dispense(NOW);
        warfarin.cancel("a rash");
        prescriptions.save(warfarin);

        assertThat(ask(patient).getFirst().getPrescriptionsList()).isEmpty();
    }

    @Test
    void theNewestComesFirst() {
        issued(WARFARIN, NOW.minus(Duration.ofDays(20)));
        issued(SILDENAFIL, NOW.minus(Duration.ofDays(1)));
        issued(NITROGLYCERIN, NOW.minus(Duration.ofDays(7)));

        assertThat(ask(patient).getFirst().getPrescriptionsList())
                .extracting(PrescriptionSummary::getCode)
                .containsExactly(SILDENAFIL.code(), NITROGLYCERIN.code(), WARFARIN.code());
    }

    @Test
    void everyPatientOfTheRequestIsInTheAnswerWithTheirOwnPrescriptions() {
        UUID nobody = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        prescriptions.save(prescription(patient, WARFARIN, 0));
        prescriptions.save(prescription(other, SILDENAFIL, 0));

        List<PatientPrescriptions> found = ask(other, nobody, patient, other);

        assertThat(found)
                .extracting(PatientPrescriptions::getPatientId)
                .containsExactly(other.toString(), nobody.toString(), patient.toString());
        assertThat(found.getFirst().getPrescriptionsList())
                .extracting(PrescriptionSummary::getCode)
                .containsExactly(SILDENAFIL.code());
        assertThat(found.get(1).getPrescriptionsList()).isEmpty();
        assertThat(found.get(2).getPrescriptionsList())
                .extracting(PrescriptionSummary::getCode)
                .containsExactly(WARFARIN.code());
    }

    @Test
    void aHundredPatientsCostAsManyQueriesAsOne() {
        UUID[] many = Stream.generate(UUID::randomUUID).limit(100).toArray(UUID[]::new);
        prescriptions.save(prescription(many[0], WARFARIN, 0));
        prescriptions.save(prescription(many[99], SILDENAFIL, 0));
        Statistics statistics = entityManagers.unwrap(SessionFactory.class).getStatistics();

        statistics.clear();
        ask(many[0]);
        assertThat(statistics.getPrepareStatementCount()).isOne();

        statistics.clear();
        assertThat(ask(many)).hasSize(100);
        assertThat(statistics.getPrepareStatementCount()).isOne();
    }

    @Test
    void nobodyAskedForMeansNothingFound() {
        assertThat(ask()).isEmpty();
    }

    @Test
    void aBadRequestIsRefused() {
        assertRefused(
                "SERVICE",
                BatchGetCurrentPrescriptionsRequest.newBuilder()
                        .addPatientIds("42")
                        .build(),
                Status.Code.INVALID_ARGUMENT);
        assertRefused(
                "SERVICE",
                BatchGetCurrentPrescriptionsRequest.newBuilder()
                        .addAllPatientIds(Collections.nCopies(101, patient.toString()))
                        .build(),
                Status.Code.INVALID_ARGUMENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "PRACTITIONER", "PHARMACIST"})
    void aPersonIsRefused(String role) {
        assertRefused(role, BatchGetCurrentPrescriptionsRequest.getDefaultInstance(), Status.Code.PERMISSION_DENIED);
    }

    private void assertRefused(String role, BatchGetCurrentPrescriptionsRequest request, Status.Code expected) {
        PrescriptionLookupServiceBlockingStub service = stubAs(role);
        assertThatThrownBy(() -> service.batchGetCurrentPrescriptions(request))
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        e -> assertThat(e.getStatus().getCode()).isEqualTo(expected));
    }

    private List<PatientPrescriptions> ask(UUID... patients) {
        return stubAs("SERVICE")
                .batchGetCurrentPrescriptions(BatchGetCurrentPrescriptionsRequest.newBuilder()
                        .addAllPatientIds(
                                Stream.of(patients).map(UUID::toString).toList())
                        .build())
                .getPatientsList();
    }

    private PrescriptionLookupServiceBlockingStub stubAs(String role) {
        when(jwtDecoder.decode(role))
                .thenReturn(Jwt.withTokenValue(role)
                        .header("alg", "none")
                        .subject(role)
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .build());
        return PrescriptionLookupServiceGrpc.newBlockingStub(channels.createChannel("pharmacy"))
                .withInterceptors(new BearerTokenAuthenticationInterceptor(role))
                .withDeadlineAfter(10, TimeUnit.SECONDS);
    }

    private void completed(CodedConcept drug, Instant handedOut) {
        Prescription prescription = prescription(patient, drug, 0);
        prescription.dispense(handedOut);
        prescriptions.save(prescription);
    }

    private void issued(CodedConcept drug, Instant time) {
        prescriptions.save(Prescription.builder()
                .encounterId(UUID.randomUUID())
                .patientId(patient)
                .practitionerId(UUID.randomUUID())
                .code(drug.code())
                .display(drug.display())
                .dosage("1 tablet each evening")
                .quantity(30)
                .daysSupply(30)
                .refills(0)
                .issuedAt(time)
                .build());
    }
}
