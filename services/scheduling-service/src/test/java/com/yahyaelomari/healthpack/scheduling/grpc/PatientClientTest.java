package com.yahyaelomari.healthpack.scheduling.grpc;

import io.grpc.Metadata;
import org.springframework.boot.micrometer.tracing.test.autoconfigure.AutoConfigureTracing;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.grpc.server.GlobalServerInterceptor;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.redis.testcontainers.RedisContainer;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import com.yahyaelomari.healthpack.scheduling.exception.PatientServiceUnavailableException;
import com.yahyaelomari.healthpack.scheduling.support.AbstractIntegrationTest;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.grpc.server.service.GrpcService;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/**
 * No mocking of PatientClient itself here — a fake PatientLookupService runs
 * in-process and this proves the stub built in PatientClient's constructor
 * can really reach it over gRPC, not just that the Java wiring compiles.
 *
 * <p>Service tokens are switched off: this test is about the call and its failures, and there is no
 * Keycloak here to issue one. IdentityGrpcServiceTest covers what a server does with tokens.
 *
 * <p>Extends AbstractIntegrationTest even though this test never touches the
 * database: {@code @SpringBootTest} boots the whole application context,
 * including the real JPA/DataSource auto-configuration, so it still needs a
 * real Postgres to connect to — without this it only "worked" by accident,
 * on a machine that happened to have one already running on the default port.
 */
// Tests run without tracing unless they ask for it. Nothing is sent to a collector.
@SpringBootTest(properties = {"management.tracing.export.otlp.enabled=false", "spring.autoconfigure.exclude="
        + "com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration,"
        + "com.yahyaelomari.healthpack.common.grpc.ServiceTokenServerAutoConfiguration,"
        + "org.springframework.boot.grpc.server.autoconfigure.security.GrpcServerSecurityAutoConfiguration,"
        + "org.springframework.boot.grpc.server.autoconfigure.security.GrpcServerOAuth2ResourceServerAutoConfiguration"})
@AutoConfigureTracing
@AutoConfigureTestGrpcTransport
@AutoConfigureMockMvc
class PatientClientTest extends AbstractIntegrationTest {

    // Started once and never stopped here: Ryuk removes it when the test run ends.
    private static final RedisContainer REDIS = new RedisContainer("redis:8-alpine");

    private static final Queue<String> TRACES = new ConcurrentLinkedQueue<>();

    @Autowired
    private PatientClient patientClient;

    @Autowired
    private CacheManager caches;

    @Autowired
    private MockMvc mockMvc;

    @DynamicPropertySource
    static void redis(DynamicPropertyRegistry properties) {
        REDIS.start();
        properties.add("spring.data.redis.host", REDIS::getRedisHost);
        properties.add("spring.data.redis.port", REDIS::getRedisPort);
    }

    @Test
    void anActivePatientIsAskedAboutOnce() {
        UUID id = FakePatientLookupService.KNOWN_TOO_ID;

        assertThat(patientClient.stateOf(id)).isEqualTo(PatientState.ACTIVE);
        // Entries are written to Redis in the background
        await().until(() -> caches.getCache("patient-state").get(id) != null);
        assertThat(patientClient.stateOf(id)).isEqualTo(PatientState.ACTIVE);

        assertThat(FakePatientLookupService.CALLS).containsEntry(id, 1);
    }

    @Test
    void aPatientWhoLeftIsAskedAboutAgain() {
        UUID id = FakePatientLookupService.CLOSED_ID;

        assertThat(patientClient.stateOf(id)).isEqualTo(PatientState.CLOSED);
        assertThat(patientClient.stateOf(id)).isEqualTo(PatientState.CLOSED);

        assertThat(FakePatientLookupService.CALLS).containsEntry(id, 2);
    }

    @Test
    void aPatientWhoIsMissingIsAskedAboutAgain() {
        UUID id = UUID.randomUUID();

        assertThat(patientClient.stateOf(id)).isEqualTo(PatientState.MISSING);
        assertThat(patientClient.stateOf(id)).isEqualTo(PatientState.MISSING);

        assertThat(FakePatientLookupService.CALLS).containsEntry(id, 2);
    }

    @Test
    void aPatientTheServerKnowsIsActive() {
        assertThat(patientClient.stateOf(FakePatientLookupService.KNOWN_ID)).isEqualTo(PatientState.ACTIVE);
    }

    @Test
    void aPatientTheServerDoesNotKnowIsMissing() {
        assertThat(patientClient.stateOf(UUID.randomUUID())).isEqualTo(PatientState.MISSING);
    }

    @Test
    void aPatientServiceThatNeverAnswersIsReportedAsUnavailable() {
        assertThatThrownBy(() -> patientClient.stateOf(FakePatientLookupService.HANGING_ID))
                .isInstanceOf(PatientServiceUnavailableException.class);
    }

    @Test
    void aPatientServiceThatIsDownIsReportedAsUnavailable() {
        assertThatThrownBy(() -> patientClient.stateOf(FakePatientLookupService.DOWN_ID))
                .isInstanceOf(PatientServiceUnavailableException.class);
    }

    @Test
    void aNotFoundStatusMeansThePatientDoesNotExist() {
        assertThat(patientClient.stateOf(FakePatientLookupService.NOT_FOUND_ID)).isEqualTo(PatientState.MISSING);
    }

    @Test
    void anyOtherGrpcErrorIsNotHidden() {
        assertThatThrownBy(() -> patientClient.stateOf(FakePatientLookupService.BROKEN_ID))
                .isInstanceOf(StatusRuntimeException.class);
    }

    @Test
    void aBookingAndItsPatientLookupShareOneTrace() throws Exception {
        String traceId = "4bf92f3577b34da6a3ce929d0e0e4736";

        mockMvc.perform(post("/api/v1/appointments")
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .header("traceparent", "00-" + traceId + "-00f067aa0ba902b7-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"practitionerId":"%s","patientId":"%s",
                                 "slotStart":"2099-01-05T09:00:00Z","slotEnd":"2099-01-05T09:30:00Z"}"""
                                .formatted(UUID.randomUUID(), UUID.randomUUID())))
                .andExpect(status().isNotFound());

        assertThat(TRACES).anyMatch(trace -> trace.startsWith("00-" + traceId));
    }

    @TestConfiguration
    static class FakeServerConfig {

        @Bean
        FakePatientLookupService fakePatientLookupService() {
            return new FakePatientLookupService();
        }

        @Bean
        @GlobalServerInterceptor
        ServerInterceptor traceRecorder() {
            Metadata.Key<String> traceparent = Metadata.Key.of("traceparent", Metadata.ASCII_STRING_MARSHALLER);
            return new ServerInterceptor() {
                @Override
                public <Q, R> ServerCall.Listener<Q> interceptCall(
                        ServerCall<Q, R> call, Metadata headers, ServerCallHandler<Q, R> next) {
                    TRACES.add(String.valueOf(headers.get(traceparent)));
                    return next.startCall(call, headers);
                }
            };
        }
    }

    @GrpcService
    static class FakePatientLookupService extends PatientLookupServiceGrpc.PatientLookupServiceImplBase {

        static final UUID KNOWN_ID = UUID.randomUUID();
        static final UUID KNOWN_TOO_ID = UUID.randomUUID();
        static final UUID CLOSED_ID = UUID.randomUUID();
        static final UUID HANGING_ID = UUID.randomUUID();
        static final UUID DOWN_ID = UUID.randomUUID();
        static final UUID NOT_FOUND_ID = UUID.randomUUID();
        static final UUID BROKEN_ID = UUID.randomUUID();
        static final Map<UUID, Integer> CALLS = new ConcurrentHashMap<>();

        @Override
        public void getPatient(GetPatientRequest request, StreamObserver<GetPatientResponse> responseObserver) {
            UUID id = UUID.fromString(request.getId());
            CALLS.merge(id, 1, Integer::sum);
            if (id.equals(HANGING_ID)) {
                return; // never answers: only the client's deadline ends the call
            }
            if (id.equals(DOWN_ID)) {
                responseObserver.onError(Status.UNAVAILABLE.asRuntimeException());
                return;
            }
            if (id.equals(NOT_FOUND_ID)) {
                responseObserver.onError(Status.NOT_FOUND.asRuntimeException());
                return;
            }
            if (id.equals(BROKEN_ID)) {
                responseObserver.onError(Status.INTERNAL.asRuntimeException());
                return;
            }
            boolean closed = id.equals(CLOSED_ID);
            boolean found = closed || id.equals(KNOWN_ID) || id.equals(KNOWN_TOO_ID);
            responseObserver.onNext(GetPatientResponse.newBuilder().setFound(found).setClosed(closed).build());
            responseObserver.onCompleted();
        }
    }
}
