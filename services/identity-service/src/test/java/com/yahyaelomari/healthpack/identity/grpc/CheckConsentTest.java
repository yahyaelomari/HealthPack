package com.yahyaelomari.healthpack.identity.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.identity.domain.ConsentScope;
import com.yahyaelomari.healthpack.identity.service.ConsentService;
import com.yahyaelomari.healthpack.identity.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.identity.CheckConsentRequest;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Asks the real gRPC server over an in-process channel, with the token check on and a real database behind it. The
 * tokens are made up, as in IdentityGrpcServiceTest.
 */
@SpringBootTest(
        properties =
                "spring.autoconfigure.exclude=com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration")
@AutoConfigureTestGrpcTransport
class CheckConsentTest extends AbstractIntegrationTest {

    private static final int NO_SCOPE = 0;
    private static final int ASSISTANT = 1; // as in identity.proto
    private static final int A_NEWER_SCOPE = 99;

    private final UUID patient = UUID.randomUUID();

    @Autowired
    private GrpcChannelFactory channels;

    @Autowired
    private ConsentService consents;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void issueTokens() {
        for (String role : List.of("SERVICE", "PATIENT", "PRACTITIONER", "ADMIN")) {
            when(jwtDecoder.decode(role))
                    .thenReturn(Jwt.withTokenValue(role)
                            .header("alg", "none")
                            .subject(role)
                            .claim("realm_access", Map.of("roles", List.of(role)))
                            .build());
        }
    }

    @AfterEach
    void leaveNothingBehind() {
        jdbc.sql("DELETE FROM consent").update();
        jdbc.sql("DELETE FROM outbox_event").update();
    }

    @Test
    void theAnswerFollowsEveryChangeAtOnce() {
        assertThat(isGranted()).as("never allowed").isFalse();

        consents.grant(patient, ConsentScope.AI_ASSISTANT);
        assertThat(isGranted()).as("allowed").isTrue();

        consents.withdraw(patient, ConsentScope.AI_ASSISTANT);
        assertThat(isGranted()).as("taken back").isFalse();

        consents.grant(patient, ConsentScope.AI_ASSISTANT);
        assertThat(isGranted()).as("allowed again").isTrue();
    }

    @Test
    void oneConsentSaysNothingAboutAnotherPatient() {
        consents.grant(UUID.randomUUID(), ConsentScope.AI_ASSISTANT);

        assertThat(isGranted()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not-an-id"})
    void aMalformedIdIsAnError(String id) {
        assertRefused(stubAs("SERVICE"), request(id, ASSISTANT), Status.Code.INVALID_ARGUMENT);
    }

    @ParameterizedTest
    @ValueSource(ints = {NO_SCOPE, A_NEWER_SCOPE})
    void aMissingOrUnknownScopeIsAnErrorAndNotANo(int scope) {
        assertRefused(stubAs("SERVICE"), request(patient.toString(), scope), Status.Code.INVALID_ARGUMENT);
    }

    @Test
    void aCallWithoutATokenIsRefused() {
        assertRefused(stub(), request(patient.toString(), ASSISTANT), Status.Code.UNAUTHENTICATED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "PRACTITIONER", "ADMIN"})
    void aPersonsTokenIsRefused(String role) {
        assertRefused(stubAs(role), request(patient.toString(), ASSISTANT), Status.Code.PERMISSION_DENIED);
    }

    private boolean isGranted() {
        return stubAs("SERVICE")
                .checkConsent(request(patient.toString(), ASSISTANT))
                .getGranted();
    }

    private static CheckConsentRequest request(String patientId, int scope) {
        return CheckConsentRequest.newBuilder()
                .setPatientId(patientId)
                .setScopeValue(scope)
                .build();
    }

    private IdentityServiceGrpc.IdentityServiceBlockingStub stubAs(String role) {
        return stub().withInterceptors(new BearerTokenAuthenticationInterceptor(role));
    }

    private IdentityServiceGrpc.IdentityServiceBlockingStub stub() {
        return IdentityServiceGrpc.newBlockingStub(channels.createChannel("identity"))
                .withDeadlineAfter(5, TimeUnit.SECONDS);
    }

    private static void assertRefused(
            IdentityServiceGrpc.IdentityServiceBlockingStub stub, CheckConsentRequest request, Status.Code expected) {
        assertThatThrownBy(() -> stub.checkConsent(request))
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        ex -> assertThat(ex.getStatus().getCode()).isEqualTo(expected));
    }
}
