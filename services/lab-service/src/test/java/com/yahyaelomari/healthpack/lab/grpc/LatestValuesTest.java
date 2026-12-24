package com.yahyaelomari.healthpack.lab.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.lab.domain.Flag;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.LabResult;
import com.yahyaelomari.healthpack.lab.domain.LabResult.LabResultBuilder;
import com.yahyaelomari.healthpack.lab.domain.Priority;
import com.yahyaelomari.healthpack.lab.repository.LabOrderRepository;
import com.yahyaelomari.healthpack.lab.repository.LabResultRepository;
import com.yahyaelomari.healthpack.lab.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.lab.BatchGetLatestValuesRequest;
import com.yahyaelomari.healthpack.proto.lab.LabReportLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.lab.LabReportLookupServiceGrpc.LabReportLookupServiceBlockingStub;
import com.yahyaelomari.healthpack.proto.lab.LabValue;
import com.yahyaelomari.healthpack.proto.lab.PatientValues;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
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

/** BatchGetLatestValues, asked over gRPC with a real database behind it. */
@SpringBootTest(
        properties = {
            "spring.autoconfigure.exclude=com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration",
            "spring.jpa.properties.hibernate.generate_statistics=true"
        })
@AutoConfigureTestGrpcTransport
class LatestValuesTest extends AbstractIntegrationTest {

    private static final Instant NINE = Instant.parse("2026-01-12T09:00:00Z");
    private static final String POTASSIUM = "2823-3";
    private static final String GLUCOSE = "2345-7";

    private final UUID patient = UUID.randomUUID();

    @Autowired
    private GrpcChannelFactory channels;

    @Autowired
    private LabOrderRepository orders;

    @Autowired
    private LabResultRepository results;

    @Autowired
    private EntityManagerFactory entityManagers;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @AfterEach
    void leaveNothingBehind() {
        results.deleteAll();
        orders.deleteAll();
    }

    @Test
    void onlyTheNewestValueOfEachTestIsThere() {
        measure(patient, POTASSIUM, "3.9", NINE);
        LabResult potassium = results.save(value(patient, POTASSIUM, "4.10", NINE.plus(Duration.ofDays(3)))
                .referenceLow(new BigDecimal("3.5"))
                .referenceHigh(new BigDecimal("5.1"))
                .flag(Flag.NORMAL)
                .build());
        measure(patient, POTASSIUM, "4.4", NINE.plus(Duration.ofDays(1)));
        LabResult glucose = measure(patient, GLUCOSE, "104", NINE.minus(Duration.ofDays(200)));

        assertThat(ask(patient).getFirst().getValuesList())
                .containsExactly(
                        LabValue.newBuilder()
                                .setLabOrderId(glucose.getLabOrderId().toString())
                                .setCode(GLUCOSE)
                                .setDisplay("Test " + GLUCOSE)
                                .setValue("104")
                                .setUnit("mmol/L")
                                .setMeasuredAt(LabReportGrpcService.timestamp(NINE.minus(Duration.ofDays(200))))
                                .build(),
                        LabValue.newBuilder()
                                .setLabOrderId(potassium.getLabOrderId().toString())
                                .setCode(POTASSIUM)
                                .setDisplay("Test " + POTASSIUM)
                                .setValue("4.10")
                                .setUnit("mmol/L")
                                .setReferenceLow("3.5")
                                .setReferenceHigh("5.1")
                                .setFlag("NORMAL")
                                .setMeasuredAt(LabReportGrpcService.timestamp(NINE.plus(Duration.ofDays(3))))
                                .build());
    }

    @Test
    void ofTwoValuesWithTheSameTimeTheOneThatArrivedLastCounts() {
        measure(patient, POTASSIUM, "3.9", NINE);
        measure(patient, POTASSIUM, "4.2", NINE);

        assertThat(ask(patient).getFirst().getValuesList())
                .extracting(LabValue::getValue)
                .containsExactly("4.2");
    }

    @Test
    void everyPatientOfTheRequestIsInTheAnswerWithTheirOwnValues() {
        UUID nobody = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        measure(patient, POTASSIUM, "3.9", NINE);
        measure(other, POTASSIUM, "4.2", NINE.plusSeconds(60));

        List<PatientValues> found = ask(other, nobody, patient, other);

        assertThat(found)
                .extracting(PatientValues::getPatientId)
                .containsExactly(other.toString(), nobody.toString(), patient.toString());
        assertThat(found.getFirst().getValuesList())
                .extracting(LabValue::getValue)
                .containsExactly("4.2");
        assertThat(found.get(1).getValuesList()).isEmpty();
        assertThat(found.get(2).getValuesList()).extracting(LabValue::getValue).containsExactly("3.9");
    }

    @Test
    void aHundredPatientsCostAsManyQueriesAsOne() {
        UUID[] many = Stream.generate(UUID::randomUUID).limit(100).toArray(UUID[]::new);
        measure(many[0], POTASSIUM, "3.9", NINE);
        measure(many[99], GLUCOSE, "104", NINE);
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
                BatchGetLatestValuesRequest.newBuilder().addPatientIds("42").build(),
                Status.Code.INVALID_ARGUMENT);
        assertRefused(
                "SERVICE",
                BatchGetLatestValuesRequest.newBuilder()
                        .addAllPatientIds(Collections.nCopies(101, patient.toString()))
                        .build(),
                Status.Code.INVALID_ARGUMENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "PRACTITIONER", "LAB"})
    void aPersonOrALaboratoryIsRefused(String role) {
        assertRefused(role, BatchGetLatestValuesRequest.getDefaultInstance(), Status.Code.PERMISSION_DENIED);
    }

    private void assertRefused(String role, BatchGetLatestValuesRequest request, Status.Code expected) {
        LabReportLookupServiceBlockingStub service = stubAs(role);
        assertThatThrownBy(() -> service.batchGetLatestValues(request))
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        e -> assertThat(e.getStatus().getCode()).isEqualTo(expected));
    }

    private List<PatientValues> ask(UUID... patients) {
        return stubAs("SERVICE")
                .batchGetLatestValues(BatchGetLatestValuesRequest.newBuilder()
                        .addAllPatientIds(
                                Stream.of(patients).map(UUID::toString).toList())
                        .build())
                .getPatientsList();
    }

    private LabReportLookupServiceBlockingStub stubAs(String role) {
        when(jwtDecoder.decode(role))
                .thenReturn(Jwt.withTokenValue(role)
                        .header("alg", "none")
                        .subject(role)
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .build());
        return LabReportLookupServiceGrpc.newBlockingStub(channels.createChannel("lab"))
                .withInterceptors(new BearerTokenAuthenticationInterceptor(role))
                .withDeadlineAfter(10, TimeUnit.SECONDS);
    }

    private LabResult measure(UUID patientId, String code, String value, Instant time) {
        return results.save(value(patientId, code, value, time).build());
    }

    /** Each value has an order of its own, as when the same test is ordered again. */
    private LabResultBuilder value(UUID patientId, String code, String value, Instant time) {
        LabOrder order = orders.save(LabOrder.builder()
                .encounterId(UUID.randomUUID())
                .patientId(patientId)
                .practitionerId(UUID.randomUUID())
                .code(code)
                .display("Test " + code)
                .priority(Priority.ROUTINE)
                .orderedAt(time)
                .build());
        return LabResult.builder()
                .labOrderId(order.getId())
                .patientId(patientId)
                .code(code)
                .display("Test " + code)
                .value(new BigDecimal(value))
                .unit("mmol/L")
                .measuredAt(time);
    }
}
