package com.yahyaelomari.healthpack.lab.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.lab.domain.Flag;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.LabResult;
import com.yahyaelomari.healthpack.lab.domain.Priority;
import com.yahyaelomari.healthpack.lab.repository.LabOrderRepository;
import com.yahyaelomari.healthpack.lab.repository.LabResultRepository;
import com.yahyaelomari.healthpack.lab.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportRequest;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportResponse;
import com.yahyaelomari.healthpack.proto.lab.GetLabReportResponse.Outcome;
import com.yahyaelomari.healthpack.proto.lab.LabReportLookupServiceGrpc;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.grpc.client.interceptor.security.BearerTokenAuthenticationInterceptor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** The real server, asked over gRPC. */
@SpringBootTest(
        properties =
                "spring.autoconfigure.exclude=com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration")
@AutoConfigureTestGrpcTransport
class LabReportGrpcServiceTest extends AbstractIntegrationTest {

    private static final Instant NINE = Instant.parse("2026-01-12T09:00:00Z");

    @Autowired
    private GrpcChannelFactory channels;

    @Autowired
    private LabOrderRepository orders;

    @Autowired
    private LabResultRepository results;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @AfterEach
    void leaveNothingBehind() {
        results.deleteAll();
        orders.deleteAll();
    }

    @ParameterizedTest
    @CsvSource({
        "NORMAL, NORMAL,        NORMAL",
        "NORMAL, LOW,           ABNORMAL",
        "HIGH,   ,              ABNORMAL",
        "HIGH,   CRITICAL_LOW,  CRITICAL",
        ",       CRITICAL_HIGH, CRITICAL",
        "NORMAL, ,              OUTCOME_UNSPECIFIED",
    })
    void theWorstValueSpeaksForTheWholeReport(Flag potassium, Flag sodium, Outcome expected) {
        LabOrder order = order();
        order.markResulted();
        String id = orders.saveAndFlush(order).getId().toString();
        value(order, "2823-3", potassium);
        value(order, "2951-2", sodium);

        assertThat(ask("SERVICE", id))
                .isEqualTo(GetLabReportResponse.newBuilder()
                        .setFound(true)
                        .setCode("24321-2")
                        .setDisplay("Basic metabolic panel")
                        .setOutcome(expected)
                        .build());
    }

    @Test
    void anOrderThatWaitsAndAnUnknownOneHaveNoReport() {
        String waiting = orders.saveAndFlush(order()).getId().toString();

        assertThat(ask("SERVICE", waiting).getFound()).isFalse();
        assertThat(ask("SERVICE", UUID.randomUUID().toString()).getFound()).isFalse();
    }

    @Test
    void somethingElseThanAnIdIsTheCallersMistake() {
        assertRefused("SERVICE", "not-an-id", Status.Code.INVALID_ARGUMENT);
    }

    @Test
    void aPersonsTokenIsRefused() {
        assertRefused("PRACTITIONER", UUID.randomUUID().toString(), Status.Code.PERMISSION_DENIED);
    }

    private void assertRefused(String role, String id, Status.Code expected) {
        assertThatThrownBy(() -> ask(role, id))
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        e -> assertThat(e.getStatus().getCode()).isEqualTo(expected));
    }

    private GetLabReportResponse ask(String role, String id) {
        when(jwtDecoder.decode(role))
                .thenReturn(Jwt.withTokenValue(role)
                        .header("alg", "none")
                        .subject(role)
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .build());
        return LabReportLookupServiceGrpc.newBlockingStub(channels.createChannel("lab"))
                .withInterceptors(new BearerTokenAuthenticationInterceptor(role))
                .withDeadlineAfter(5, TimeUnit.SECONDS)
                .getLabReport(GetLabReportRequest.newBuilder().setLabOrderId(id).build());
    }

    private static LabOrder order() {
        return LabOrder.builder()
                .encounterId(UUID.randomUUID())
                .patientId(UUID.randomUUID())
                .practitionerId(UUID.randomUUID())
                .code("24321-2")
                .display("Basic metabolic panel")
                .priority(Priority.ROUTINE)
                .orderedAt(NINE)
                .build();
    }

    private void value(LabOrder order, String code, Flag flag) {
        results.saveAndFlush(LabResult.builder()
                .labOrderId(order.getId())
                .patientId(order.getPatientId())
                .code(code)
                .display("Something measured")
                .value(new BigDecimal("4.2"))
                .unit("mmol/L")
                .flag(flag)
                .measuredAt(NINE)
                .build());
    }
}
