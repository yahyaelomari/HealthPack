package com.yahyaelomari.healthpack.clinical.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.clinical.domain.Encounter;
import com.yahyaelomari.healthpack.clinical.domain.EncounterStatus;
import com.yahyaelomari.healthpack.clinical.domain.EncounterType;
import com.yahyaelomari.healthpack.clinical.repository.EncounterRepository;
import com.yahyaelomari.healthpack.clinical.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.encounter.BatchGetEncountersRequest;
import com.yahyaelomari.healthpack.proto.encounter.BatchGetEncountersResponse;
import com.yahyaelomari.healthpack.proto.encounter.EncounterLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.encounter.EncounterLookupServiceGrpc.EncounterLookupServiceBlockingStub;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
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

/** Asks as another service does, with a real database behind it. */
@SpringBootTest(
        properties =
                "spring.autoconfigure.exclude=com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration")
@AutoConfigureTestGrpcTransport
class EncounterGrpcServiceTest extends AbstractIntegrationTest {

    private static final Instant NINE = Instant.parse("2026-01-12T09:00:00.123456Z");

    @Autowired
    private GrpcChannelFactory channels;

    @Autowired
    private EncounterRepository encounters;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void visitsComeBackInTheOrderOfTheRequestAndUnknownIdsAreListed() {
        Encounter open = encounters.save(visit(null));
        UUID appointment = UUID.randomUUID();
        Encounter closed = visit(appointment);
        closed.finish(NINE.plusSeconds(900));
        encounters.save(closed);
        UUID unknown = UUID.randomUUID();

        BatchGetEncountersResponse answer = ask(closed.getId(), unknown, open.getId(), closed.getId());

        assertThat(answer.getMissingIdsList()).containsExactly(unknown.toString());
        assertThat(answer.getEncountersList())
                .extracting(EncounterSummary::getId)
                .containsExactly(closed.getId().toString(), open.getId().toString());

        EncounterSummary first = answer.getEncounters(0);
        assertThat(first.getPatientId()).isEqualTo(closed.getPatientId().toString());
        assertThat(first.getPractitionerId())
                .isEqualTo(closed.getPractitionerId().toString());
        assertThat(first.getAppointmentId()).isEqualTo(appointment.toString());
        assertThat(first.getStatus()).isEqualTo(EncounterSummary.Status.FINISHED);
        assertThat(first.getType()).isEqualTo(EncounterSummary.Type.VIRTUAL);
        assertThat(first.getStartedAt().getSeconds()).isEqualTo(NINE.getEpochSecond());
        assertThat(first.getStartedAt().getNanos()).isEqualTo(123_456_000);
        assertThat(first.getEndedAt().getSeconds()).isEqualTo(NINE.getEpochSecond() + 900);

        EncounterSummary second = answer.getEncounters(1);
        assertThat(second.getStatus()).isEqualTo(EncounterSummary.Status.IN_PROGRESS);
        assertThat(second.hasAppointmentId()).isFalse();
        assertThat(second.hasEndedAt()).isFalse();
    }

    @Test
    void noIdsGetAnEmptyAnswer() {
        assertThat(ask()).isEqualTo(BatchGetEncountersResponse.getDefaultInstance());
    }

    @Test
    void aBadRequestIsRefused() {
        BatchGetEncountersRequest noId =
                BatchGetEncountersRequest.newBuilder().addIds("42").build();
        BatchGetEncountersRequest tooMany = BatchGetEncountersRequest.newBuilder()
                .addAllIds(Collections.nCopies(101, UUID.randomUUID().toString()))
                .build();

        assertRefused(stubAs("SERVICE"), noId, Status.Code.INVALID_ARGUMENT);
        assertRefused(stubAs("SERVICE"), tooMany, Status.Code.INVALID_ARGUMENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "PRACTITIONER", "ADMIN"})
    void aPersonIsRefused(String role) {
        assertRefused(stubAs(role), BatchGetEncountersRequest.getDefaultInstance(), Status.Code.PERMISSION_DENIED);
    }

    @ParameterizedTest
    @EnumSource
    void everyTypeHasACounterpart(EncounterType type) {
        assertThat(EncounterSummary.Type.valueOf(type.name())).isNotNull();
    }

    @ParameterizedTest
    @EnumSource
    void everyStatusHasACounterpart(EncounterStatus status) {
        assertThat(EncounterSummary.Status.valueOf(status.name())).isNotNull();
    }

    private BatchGetEncountersResponse ask(UUID... ids) {
        return stubAs("SERVICE")
                .batchGetEncounters(BatchGetEncountersRequest.newBuilder()
                        .addAllIds(List.of(ids).stream().map(UUID::toString).toList())
                        .build());
    }

    private EncounterLookupServiceBlockingStub stubAs(String role) {
        when(jwtDecoder.decode(role))
                .thenReturn(Jwt.withTokenValue(role)
                        .header("alg", "none")
                        .subject(role)
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .build());
        return EncounterLookupServiceGrpc.newBlockingStub(channels.createChannel("clinical"))
                .withDeadlineAfter(5, TimeUnit.SECONDS)
                .withInterceptors(new BearerTokenAuthenticationInterceptor(role));
    }

    private static void assertRefused(
            EncounterLookupServiceBlockingStub stub, BatchGetEncountersRequest request, Status.Code expected) {
        assertThatThrownBy(() -> stub.batchGetEncounters(request))
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        ex -> assertThat(ex.getStatus().getCode()).isEqualTo(expected));
    }

    private static Encounter visit(UUID appointment) {
        return Encounter.builder()
                .patientId(UUID.randomUUID())
                .practitionerId(UUID.randomUUID())
                .appointmentId(appointment)
                .type(EncounterType.VIRTUAL)
                .startedAt(NINE)
                .build();
    }
}
