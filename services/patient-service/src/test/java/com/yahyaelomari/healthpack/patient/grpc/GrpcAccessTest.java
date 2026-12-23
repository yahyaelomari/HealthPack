package com.yahyaelomari.healthpack.patient.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.patient.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc.PatientLookupServiceBlockingStub;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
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

/** Who may look patients up over gRPC. PatientGrpcServiceTest covers what the lookup answers. */
@SpringBootTest(
        properties =
                "spring.autoconfigure.exclude=com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration")
@AutoConfigureTestGrpcTransport
class GrpcAccessTest extends AbstractIntegrationTest {

    private static final GetPatientRequest UNKNOWN_PATIENT =
            GetPatientRequest.newBuilder().setId(UUID.randomUUID().toString()).build();

    @Autowired
    private GrpcChannelFactory channels;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void anotherServiceGetsAnAnswer() {
        assertThat(stubAs("SERVICE").getPatient(UNKNOWN_PATIENT).getFound()).isFalse();
    }

    @Test
    void aCallWithoutATokenIsRefused() {
        assertRefused(stub(), Status.Code.UNAUTHENTICATED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "PRACTITIONER", "ADMIN"})
    void aPersonsTokenIsRefused(String role) {
        assertRefused(stubAs(role), Status.Code.PERMISSION_DENIED);
    }

    private PatientLookupServiceBlockingStub stubAs(String role) {
        when(jwtDecoder.decode(role))
                .thenReturn(Jwt.withTokenValue(role)
                        .header("alg", "none")
                        .subject(role)
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .build());
        return stub().withInterceptors(new BearerTokenAuthenticationInterceptor(role));
    }

    private PatientLookupServiceBlockingStub stub() {
        return PatientLookupServiceGrpc.newBlockingStub(channels.createChannel("patient"))
                .withDeadlineAfter(5, TimeUnit.SECONDS);
    }

    private static void assertRefused(PatientLookupServiceBlockingStub stub, Status.Code expected) {
        assertThatThrownBy(() -> stub.getPatient(UNKNOWN_PATIENT))
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        ex -> assertThat(ex.getStatus().getCode()).isEqualTo(expected));
    }
}
