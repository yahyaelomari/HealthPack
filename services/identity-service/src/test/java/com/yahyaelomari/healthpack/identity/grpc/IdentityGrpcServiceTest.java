package com.yahyaelomari.healthpack.identity.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.identity.service.LinkedIds;
import com.yahyaelomari.healthpack.identity.service.UserLinkService;
import com.yahyaelomari.healthpack.identity.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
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

/**
 * Calls the real gRPC server over an in-process channel, with the token check on. The tokens are
 * made up here and the decoder accepts them, so what is tested is what each role may do.
 */
@SpringBootTest(
        properties =
                "spring.autoconfigure.exclude=com.yahyaelomari.healthpack.common.grpc.ServiceTokenClientAutoConfiguration")
@AutoConfigureTestGrpcTransport
class IdentityGrpcServiceTest extends AbstractIntegrationTest {

    @Autowired
    private GrpcChannelFactory channels;

    @MockitoBean
    private UserLinkService userLinkService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @BeforeEach
    void issueTokens() {
        for (String role : List.of("SERVICE", "PATIENT", "ADMIN")) {
            when(jwtDecoder.decode(role))
                    .thenReturn(Jwt.withTokenValue(role)
                            .header("alg", "none")
                            .subject(role)
                            .claim("realm_access", Map.of("roles", List.of(role)))
                            .build());
        }
    }

    @Test
    void aCallWithoutATokenIsRefused() {
        IdentityServiceGrpc.IdentityServiceBlockingStub stub = stub();

        assertStatus(() -> stub.resolveSubject(request("sub-1")), Status.Code.UNAUTHENTICATED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "ADMIN"})
    void aPersonsTokenIsRefused(String role) {
        IdentityServiceGrpc.IdentityServiceBlockingStub stub = stubAs(role);

        assertStatus(() -> stub.resolveSubject(request("sub-1")), Status.Code.PERMISSION_DENIED);
        verifyNoInteractions(userLinkService);
    }

    @Test
    void aLinkedLoginResolvesToItsPatient() {
        UUID patientId = UUID.randomUUID();
        when(userLinkService.resolve("sub-1")).thenReturn(new LinkedIds(patientId, null));

        ResolveSubjectResponse response = resolve("sub-1");

        assertThat(response.getPatientId()).isEqualTo(patientId.toString());
        assertThat(response.hasPractitionerId()).isFalse();
    }

    @Test
    void aPractitionersLoginResolvesToThePractitioner() {
        UUID practitionerId = UUID.randomUUID();
        when(userLinkService.resolve("sub-3")).thenReturn(new LinkedIds(null, practitionerId));

        ResolveSubjectResponse response = resolve("sub-3");

        assertThat(response.getPractitionerId()).isEqualTo(practitionerId.toString());
        assertThat(response.hasPatientId()).isFalse();
    }

    @Test
    void anUnlinkedLoginIsAnEmptyAnswerAndNotAnError() {
        when(userLinkService.resolve("sub-2")).thenReturn(new LinkedIds(null, null));

        ResolveSubjectResponse response = resolve("sub-2");

        assertThat(response.hasPatientId()).isFalse();
        assertThat(response.hasPractitionerId()).isFalse();
    }

    @Test
    void aBlankSubjectIsRefused() {
        assertStatus(() -> resolve(" "), Status.Code.INVALID_ARGUMENT);
    }

    private ResolveSubjectResponse resolve(String subject) {
        return stubAs("SERVICE").resolveSubject(request(subject));
    }

    private IdentityServiceGrpc.IdentityServiceBlockingStub stubAs(String role) {
        return stub().withInterceptors(new BearerTokenAuthenticationInterceptor(role));
    }

    private IdentityServiceGrpc.IdentityServiceBlockingStub stub() {
        return IdentityServiceGrpc.newBlockingStub(channels.createChannel("identity"))
                .withDeadlineAfter(5, TimeUnit.SECONDS);
    }

    private static ResolveSubjectRequest request(String subject) {
        return ResolveSubjectRequest.newBuilder().setSubject(subject).build();
    }

    private static void assertStatus(ThrowingCallable call, Status.Code expected) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        ex -> assertThat(ex.getStatus().getCode()).isEqualTo(expected));
    }
}
