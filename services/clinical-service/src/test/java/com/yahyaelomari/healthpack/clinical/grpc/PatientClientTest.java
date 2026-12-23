package com.yahyaelomari.healthpack.clinical.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.redis.testcontainers.RedisContainer;
import com.yahyaelomari.healthpack.clinical.exception.PatientServiceUnavailableException;
import com.yahyaelomari.healthpack.clinical.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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

/**
 * No mocking of PatientClient itself here - a fake PatientLookupService runs
 * in-process and this proves the stub built in PatientClient's constructor
 * can really reach it over gRPC, not just that the Java wiring compiles.
 *
 * <p>Service tokens are switched off: this test is about the call and its failures, and there is no
 * Keycloak here to issue one. IdentityGrpcServiceTest covers what a server does with tokens.
 *
 * <p>Extends AbstractIntegrationTest even though this test never touches the
 * database: {@code @SpringBootTest} boots the whole application context,
 * including the real JPA/DataSource auto-configuration, so it still needs a
 * real Postgres to connect to.
 */
@SpringBootTest(properties = "spring.autoconfigure.exclude="
        + "com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration,"
        + "com.yahyaelomari.healthpack.common.grpc.ServiceTokenServerAutoConfiguration,"
        + "org.springframework.boot.grpc.server.autoconfigure.security.GrpcServerSecurityAutoConfiguration,"
        + "org.springframework.boot.grpc.server.autoconfigure.security.GrpcServerOAuth2ResourceServerAutoConfiguration")
@AutoConfigureTestGrpcTransport
class PatientClientTest extends AbstractIntegrationTest {

    // Started once and never stopped here: Ryuk removes it when the test run ends.
    private static final RedisContainer REDIS = new RedisContainer("redis:8-alpine");

    @Autowired
    private PatientClient patientClient;

    @Autowired
    private CacheManager caches;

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

    @TestConfiguration
    static class FakeServerConfig {

        @Bean
        FakePatientLookupService fakePatientLookupService() {
            return new FakePatientLookupService();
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
            responseObserver.onNext(
                    GetPatientResponse.newBuilder().setFound(found).setClosed(closed).build());
            responseObserver.onCompleted();
        }
    }
}
