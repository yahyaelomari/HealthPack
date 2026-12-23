package com.yahyaelomari.healthpack.scheduling.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.proto.practitioner.GetPractitionerContactRequest;
import com.yahyaelomari.healthpack.proto.practitioner.GetPractitionerContactResponse;
import com.yahyaelomari.healthpack.proto.practitioner.PractitionerLookupServiceGrpc;
import com.yahyaelomari.healthpack.scheduling.domain.Practitioner;
import com.yahyaelomari.healthpack.scheduling.domain.Specialty;
import com.yahyaelomari.healthpack.scheduling.repository.PractitionerRepository;
import com.yahyaelomari.healthpack.scheduling.support.AbstractIntegrationTest;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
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
class PractitionerGrpcServiceTest extends AbstractIntegrationTest {

    @Autowired
    private GrpcChannelFactory channels;

    @Autowired
    private PractitionerRepository practitioners;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @AfterEach
    void leaveNothingBehind() {
        practitioners.deleteAll();
    }

    @Test
    void theAddressAndTheNumberAreInTheAnswer() {
        Practitioner practitioner = newPractitioner();
        practitioner.reachAt("jamie.doe@clinic.example", "+33 6 12 34 56 78");

        assertThat(ask("SERVICE", idOf(practitioner)))
                .isEqualTo(GetPractitionerContactResponse.newBuilder()
                        .setFound(true)
                        .setEmail("jamie.doe@clinic.example")
                        .setPhone("+33 6 12 34 56 78")
                        .build());
    }

    @Test
    void aPractitionerWithoutAnAddressIsStillFound() {
        assertThat(ask("SERVICE", idOf(newPractitioner())))
                .isEqualTo(GetPractitionerContactResponse.newBuilder()
                        .setFound(true)
                        .build());
    }

    @Test
    void anUnknownPractitionerIsNoError() {
        assertThat(ask("SERVICE", UUID.randomUUID().toString()).getFound()).isFalse();
    }

    @Test
    void somethingElseThanAnIdIsTheCallersMistake() {
        assertRefused("SERVICE", "not-an-id", Status.Code.INVALID_ARGUMENT);
    }

    @Test
    void aPersonsTokenIsRefused() {
        assertRefused("ADMIN", UUID.randomUUID().toString(), Status.Code.PERMISSION_DENIED);
    }

    private void assertRefused(String role, String id, Status.Code expected) {
        assertThatThrownBy(() -> ask(role, id))
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        e -> assertThat(e.getStatus().getCode()).isEqualTo(expected));
    }

    private GetPractitionerContactResponse ask(String role, String id) {
        when(jwtDecoder.decode(role))
                .thenReturn(Jwt.withTokenValue(role)
                        .header("alg", "none")
                        .subject(role)
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .build());
        return PractitionerLookupServiceGrpc.newBlockingStub(channels.createChannel("scheduling"))
                .withInterceptors(new BearerTokenAuthenticationInterceptor(role))
                .withDeadlineAfter(5, TimeUnit.SECONDS)
                .getPractitionerContact(
                        GetPractitionerContactRequest.newBuilder().setId(id).build());
    }

    private String idOf(Practitioner practitioner) {
        return practitioners.save(practitioner).getId().toString();
    }

    private static Practitioner newPractitioner() {
        return new Practitioner(UUID.randomUUID().toString().substring(0, 10), "Dr. Jamie Doe", Specialty.CARDIOLOGY);
    }
}
