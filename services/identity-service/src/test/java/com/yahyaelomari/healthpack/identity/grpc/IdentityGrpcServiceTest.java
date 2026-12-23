package com.yahyaelomari.healthpack.identity.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.identity.service.LinkedIds;
import com.yahyaelomari.healthpack.identity.service.UserLinkService;
import com.yahyaelomari.healthpack.identity.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.grpc.test.autoconfigure.AutoConfigureTestGrpcTransport;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Calls the real gRPC server over an in-process channel. */
@SpringBootTest
@AutoConfigureTestGrpcTransport
class IdentityGrpcServiceTest extends AbstractIntegrationTest {

    @Autowired
    private GrpcChannelFactory channels;

    @MockitoBean
    private UserLinkService userLinkService;

    @Test
    void aLinkedLoginResolvesToItsPatient() {
        UUID patientId = UUID.randomUUID();
        when(userLinkService.resolve("sub-1")).thenReturn(new LinkedIds(patientId, null));

        ResolveSubjectResponse response = resolve("sub-1");

        assertThat(response.getPatientId()).isEqualTo(patientId.toString());
        assertThat(response.hasPractitionerId()).isFalse();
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
        assertThatThrownBy(() -> resolve(" "))
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        ex -> assertThat(ex.getStatus().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT));
    }

    private ResolveSubjectResponse resolve(String subject) {
        return IdentityServiceGrpc.newBlockingStub(channels.createChannel("identity"))
                .withDeadlineAfter(5, TimeUnit.SECONDS)
                .resolveSubject(
                        ResolveSubjectRequest.newBuilder().setSubject(subject).build());
    }
}
