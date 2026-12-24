package com.yahyaelomari.healthpack.ai.grpc;

import com.yahyaelomari.healthpack.ai.exception.UnavailableException;
import com.yahyaelomari.healthpack.common.grpc.GrpcCalls;
import com.yahyaelomari.healthpack.proto.identity.CheckConsentRequest;
import com.yahyaelomari.healthpack.proto.identity.CheckConsentResponse;
import com.yahyaelomari.healthpack.proto.identity.ConsentScope;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks identity-service what a patient allows. */
@Component
public class ConsentClient {

    private final IdentityServiceGrpc.IdentityServiceBlockingStub stub;
    private final Duration deadline;

    public ConsentClient(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.identity.deadline}") Duration deadline) {
        this.stub = IdentityServiceGrpc.newBlockingStub(channels.createChannel("identity"));
        this.deadline = deadline;
    }

    /**
     * Whether the assistant may read the patient's documents right now. Never keep the answer: the patient can change it
     * at any moment.
     *
     * @throws UnavailableException when nobody knows. That is never a yes
     */
    public boolean allowsAssistant(UUID patientId) {
        CheckConsentRequest request = CheckConsentRequest.newBuilder()
                .setPatientId(patientId.toString())
                .setScope(ConsentScope.AI_ASSISTANT)
                .build();
        return GrpcCalls.find(
                        stub,
                        deadline,
                        timed -> timed.checkConsent(request),
                        e -> new UnavailableException("identity-service doesn't say what the patient allows", e))
                .filter(CheckConsentResponse::getGranted)
                .isPresent();
    }
}
