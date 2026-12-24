package com.yahyaelomari.healthpack.clinical.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.clinical.domain.Condition;
import com.yahyaelomari.healthpack.clinical.domain.Encounter;
import com.yahyaelomari.healthpack.clinical.domain.EncounterType;
import com.yahyaelomari.healthpack.clinical.domain.LabOutcome;
import com.yahyaelomari.healthpack.clinical.domain.LabReport;
import com.yahyaelomari.healthpack.clinical.domain.Observation;
import com.yahyaelomari.healthpack.clinical.domain.TimelineKind;
import com.yahyaelomari.healthpack.clinical.repository.ConditionRepository;
import com.yahyaelomari.healthpack.clinical.repository.EncounterRepository;
import com.yahyaelomari.healthpack.clinical.repository.LabReportRepository;
import com.yahyaelomari.healthpack.clinical.repository.ObservationRepository;
import com.yahyaelomari.healthpack.clinical.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.timeline.BatchGetTimelinesRequest;
import com.yahyaelomari.healthpack.proto.timeline.PatientTimeline;
import com.yahyaelomari.healthpack.proto.timeline.TimelineEntry;
import com.yahyaelomari.healthpack.proto.timeline.TimelineEntry.Kind;
import com.yahyaelomari.healthpack.proto.timeline.TimelineLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.timeline.TimelineLookupServiceGrpc.TimelineLookupServiceBlockingStub;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.grpc.client.interceptor.security.BearerTokenAuthenticationInterceptor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Asks as another service does, with a real database behind it. Every test has patients of its own. */
@SpringBootTest(
        properties = {
            "spring.autoconfigure.exclude=com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration",
            "spring.jpa.properties.hibernate.generate_statistics=true"
        })
@AutoConfigureTestGrpcTransport
class TimelineGrpcServiceTest extends AbstractIntegrationTest {

    private static final Instant NINE = Instant.parse("2026-01-12T09:00:00Z");

    private final UUID patient = UUID.randomUUID();

    @Autowired
    private GrpcChannelFactory channels;

    @Autowired
    private EncounterRepository encounters;

    @Autowired
    private ObservationRepository observations;

    @Autowired
    private ConditionRepository conditions;

    @Autowired
    private LabReportRepository labReports;

    @Autowired
    private EntityManagerFactory entityManagers;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void eachKindHasItsOwnFieldsAndTheNewestComesFirst() {
        Encounter visit = visit(patient, NINE);
        Observation weight = weight(visit, "70.5", NINE.plusSeconds(300));
        Condition headache = conditions.save(Condition.builder()
                .encounterId(visit.getId())
                .code("R51.9")
                .display("Headache, unspecified")
                .recordedAt(NINE.plusSeconds(600))
                .build());
        LabReport panel = labReports.save(LabReport.builder()
                .labOrderId(UUID.randomUUID())
                .encounterId(visit.getId())
                .code("24321-2")
                .display("Basic metabolic panel")
                .outcome(LabOutcome.CRITICAL)
                .reportedAt(NINE.plusSeconds(7200))
                .build());

        List<TimelineEntry> entries = ask(0, patient).getFirst().getEntriesList();

        assertThat(entries)
                .containsExactly(
                        entry(visit, panel.getLabOrderId(), Kind.LAB_REPORT, 7200)
                                .setStatus("CRITICAL")
                                .setCode("24321-2")
                                .setText("Basic metabolic panel")
                                .build(),
                        entry(visit, headache.getId(), Kind.CONDITION, 600)
                                .setStatus("ACTIVE")
                                .setCode("R51.9")
                                .setText("Headache, unspecified")
                                .build(),
                        entry(visit, weight.getId(), Kind.OBSERVATION, 300)
                                .setCode("29463-7")
                                .setText("Body weight")
                                .setValue("70.5")
                                .setUnit("kg")
                                .build(),
                        entry(visit, visit.getId(), Kind.VISIT, 0)
                                .setVisitType("AMBULATORY")
                                .setStatus("IN_PROGRESS")
                                .setText("headache")
                                .build());
    }

    @ParameterizedTest
    @ValueSource(strings = {"100", "0.125", "12000"})
    void aValueKeepsItsDigitsAndIsNeverShortened(String value) {
        weight(visit(patient, NINE), value, NINE.plusSeconds(300));

        assertThat(ask(0, patient).getFirst().getEntries(0).getValue()).isEqualTo(value);
    }

    @Test
    void everyPatientOfTheRequestIsInTheAnswerWithTheirOwnEntries() {
        UUID nobody = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        visit(patient, NINE);
        Encounter theirs = visit(other, NINE.plusSeconds(86_400));
        Encounter cancelled = visit(other, NINE);
        cancelled.cancel("opened for the wrong patient");
        encounters.save(cancelled);

        List<PatientTimeline> found = ask(0, other, nobody, patient, other);

        assertThat(found)
                .extracting(PatientTimeline::getPatientId)
                .containsExactly(other.toString(), nobody.toString(), patient.toString());
        assertThat(found.getFirst().getEntriesList())
                .extracting(TimelineEntry::getId)
                .containsExactly(theirs.getId().toString());
        assertThat(found.get(1).getEntriesList()).isEmpty();
        assertThat(found.get(2).getEntriesCount()).isOne();
    }

    @Test
    void theLimitCountsForEachPatientAndKeepsTheNewest() {
        UUID other = UUID.randomUUID();
        for (int day = 0; day < 12; day++) {
            visit(patient, NINE.plusSeconds(86_400L * day));
            visit(other, NINE.plusSeconds(86_400L * day + 60));
        }

        assertThat(ask(0, patient, other))
                .extracting(PatientTimeline::getEntriesCount)
                .containsExactly(10, 10);
        assertThat(ask(50, patient))
                .extracting(PatientTimeline::getEntriesCount)
                .containsExactly(12);
        assertThat(ask(1, patient).getFirst().getEntries(0).getHappenedAt().getSeconds())
                .isEqualTo(NINE.plusSeconds(86_400L * 11).getEpochSecond());
    }

    @Test
    void aHundredPatientsCostAsManyQueriesAsOne() {
        UUID[] many = Stream.generate(UUID::randomUUID).limit(100).toArray(UUID[]::new);
        weight(visit(many[0], NINE), "70", NINE.plusSeconds(300));
        weight(visit(many[99], NINE), "80", NINE.plusSeconds(300));
        Statistics statistics = entityManagers.unwrap(SessionFactory.class).getStatistics();

        statistics.clear();
        ask(0, many[0]);
        assertThat(statistics.getPrepareStatementCount()).isOne();

        statistics.clear();
        assertThat(ask(0, many)).hasSize(100);
        assertThat(statistics.getPrepareStatementCount()).isOne();
    }

    @Test
    void nobodyAskedForMeansNothingFound() {
        assertThat(ask(0)).isEmpty();
    }

    @Test
    void aBadRequestIsRefused() {
        BatchGetTimelinesRequest.Builder request = BatchGetTimelinesRequest.newBuilder();

        assertRefused("SERVICE", request.clone().addPatientIds("42").build(), Status.Code.INVALID_ARGUMENT);
        assertRefused("SERVICE", request.clone().setLimit(51).build(), Status.Code.INVALID_ARGUMENT);
        assertRefused("SERVICE", request.clone().setLimit(-1).build(), Status.Code.INVALID_ARGUMENT);
        assertRefused(
                "SERVICE",
                request.clone()
                        .addAllPatientIds(Collections.nCopies(101, patient.toString()))
                        .build(),
                Status.Code.INVALID_ARGUMENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "PRACTITIONER", "ADMIN"})
    void aPersonIsRefused(String role) {
        assertRefused(role, BatchGetTimelinesRequest.getDefaultInstance(), Status.Code.PERMISSION_DENIED);
    }

    @ParameterizedTest
    @EnumSource
    void everyKindHasACounterpart(TimelineKind kind) {
        assertThat(Kind.valueOf(kind.name())).isNotNull();
    }

    private void assertRefused(String role, BatchGetTimelinesRequest request, Status.Code expected) {
        TimelineLookupServiceBlockingStub service = stubAs(role);
        assertThatThrownBy(() -> service.batchGetTimelines(request))
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        e -> assertThat(e.getStatus().getCode()).isEqualTo(expected));
    }

    private List<PatientTimeline> ask(int limit, UUID... patients) {
        return stubAs("SERVICE")
                .batchGetTimelines(BatchGetTimelinesRequest.newBuilder()
                        .addAllPatientIds(
                                Stream.of(patients).map(UUID::toString).toList())
                        .setLimit(limit)
                        .build())
                .getPatientsList();
    }

    private TimelineLookupServiceBlockingStub stubAs(String role) {
        when(jwtDecoder.decode(role))
                .thenReturn(Jwt.withTokenValue(role)
                        .header("alg", "none")
                        .subject(role)
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .build());
        return TimelineLookupServiceGrpc.newBlockingStub(channels.createChannel("clinical"))
                .withInterceptors(new BearerTokenAuthenticationInterceptor(role))
                .withDeadlineAfter(10, TimeUnit.SECONDS);
    }

    private static TimelineEntry.Builder entry(Encounter visit, UUID id, Kind kind, int secondsAfterNine) {
        return TimelineEntry.newBuilder()
                .setId(id.toString())
                .setKind(kind)
                .setEncounterId(visit.getId().toString())
                .setPractitionerId(visit.getPractitionerId().toString())
                .setHappenedAt(EncounterGrpcService.timestamp(NINE.plusSeconds(secondsAfterNine)));
    }

    private Encounter visit(UUID patientId, Instant start) {
        return encounters.save(Encounter.builder()
                .patientId(patientId)
                .practitionerId(UUID.randomUUID())
                .type(EncounterType.AMBULATORY)
                .startedAt(start)
                .reason("headache")
                .build());
    }

    private Observation weight(Encounter visit, String value, Instant time) {
        return observations.save(Observation.builder()
                .encounterId(visit.getId())
                .code("29463-7")
                .display("Body weight")
                .value(new BigDecimal(value))
                .unit("kg")
                .recordedAt(time)
                .build());
    }
}
