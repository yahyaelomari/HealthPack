package com.yahyaelomari.healthpack.identity.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.identity.exception.PatientServiceUnavailableException;
import com.yahyaelomari.healthpack.identity.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.grpc.server.service.GrpcService;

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
@SpringBootTest(
        properties =
                "spring.autoconfigure.exclude="
                        + "com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration,"
                        + "com.yahyaelomari.healthpack.common.grpc.ServiceTokenServerAutoConfiguration,"
                        + "org.springframework.boot.grpc.server.autoconfigure.security.GrpcServerSecurityAutoConfiguration,"
                        + "org.springframework.boot.grpc.server.autoconfigure.security.GrpcServerOAuth2ResourceServerAutoConfiguration")
@AutoConfigureTestGrpcTransport
class PatientClientTest extends AbstractIntegrationTest {

    @Autowired
    private PatientClient patientClient;

    @Test
    void existsIsTrueWhenTheFakeServerKnowsThePatient() {
        assertThat(patientClient.exists(FakePatientLookupService.KNOWN_ID)).isTrue();
    }

    @Test
    void existsIsFalseWhenTheFakeServerDoesNotKnowThePatient() {
        assertThat(patientClient.exists(UUID.randomUUID())).isFalse();
    }

    @Test
    void aPatientServiceThatNeverAnswersIsReportedAsUnavailable() {
        assertThatThrownBy(() -> patientClient.exists(FakePatientLookupService.HANGING_ID))
                .isInstanceOf(PatientServiceUnavailableException.class);
    }

    @Test
    void aPatientServiceThatIsDownIsReportedAsUnavailable() {
        assertThatThrownBy(() -> patientClient.exists(FakePatientLookupService.DOWN_ID))
                .isInstanceOf(PatientServiceUnavailableException.class);
    }

    @Test
    void aNotFoundStatusMeansThePatientDoesNotExist() {
        assertThat(patientClient.exists(FakePatientLookupService.NOT_FOUND_ID)).isFalse();
    }

    @Test
    void anyOtherGrpcErrorIsNotHidden() {
        assertThatThrownBy(() -> patientClient.exists(FakePatientLookupService.BROKEN_ID))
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
        static final UUID HANGING_ID = UUID.randomUUID();
        static final UUID DOWN_ID = UUID.randomUUID();
        static final UUID NOT_FOUND_ID = UUID.randomUUID();
        static final UUID BROKEN_ID = UUID.randomUUID();

        @Override
        public void getPatient(GetPatientRequest request, StreamObserver<GetPatientResponse> responseObserver) {
            UUID id = UUID.fromString(request.getId());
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
            boolean found = request.getId().equals(KNOWN_ID.toString());
            responseObserver.onNext(
                    GetPatientResponse.newBuilder().setFound(found).build());
            responseObserver.onCompleted();
        }
    }
}
