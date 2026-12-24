package com.yahyaelomari.healthpack.common.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.yahyaelomari.healthpack.proto.ai.AskEvent;
import com.yahyaelomari.healthpack.proto.ai.AskRequest;
import com.yahyaelomari.healthpack.proto.ai.AiAssistantServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import com.yahyaelomari.healthpack.proto.patient.GetPatientRequest;
import com.yahyaelomari.healthpack.proto.patient.GetPatientResponse;
import com.yahyaelomari.healthpack.proto.patient.PatientLookupServiceGrpc;
import io.grpc.ClientInterceptor;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.Status.Code;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.time.Duration;
import java.util.Iterator;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.grpc.client.interceptor.security.BearerTokenAuthenticationInterceptor;

/** Real gRPC calls in one process, through the interceptor as a service gets it. */
class CircuitBreakerClientInterceptorTest {

    private static final int ENOUGH_CALLS = 10;

    private final AtomicInteger asked = new AtomicInteger();
    private final AtomicInteger tokensMissed = new AtomicInteger();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private volatile Status answer = Status.OK;
    private volatile boolean keycloakIsDown;

    private Server server;
    private ManagedChannel channel;

    @BeforeEach
    void start() throws IOException {
        String name = UUID.randomUUID().toString();
        server = InProcessServerBuilder.forName(name)
                .addService(new Identity())
                .addService(new Patients())
                .addService(new Assistant())
                .build()
                .start();
        new ApplicationContextRunner()
                .withInitializer(context ->
                        context.getBeanFactory().setConversionService(ApplicationConversionService.getSharedInstance()))
                .withConfiguration(AutoConfigurations.of(CircuitBreakerAutoConfiguration.class))
                .withPropertyValues("healthpack.circuit-breaker.quiet-time=300ms")
                .run(context -> {
                    context.getBean(MeterBinder.class).bindTo(meters);
                    channel = InProcessChannelBuilder.forName(name)
                            // The last one is asked first, as in a service: the breaker, and then the token
                            .intercept(
                                    new BearerTokenAuthenticationInterceptor(this::token),
                                    context.getBean(ClientInterceptor.class))
                            .build();
                });
    }

    @AfterEach
    void stop() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    @ParameterizedTest
    @EnumSource(
            value = Code.class,
            names = {"UNAVAILABLE", "DEADLINE_EXCEEDED"})
    void aServiceThatDoesNotAnswerIsLeftAlone(Code outage) {
        answer = outage.toStatus();
        ask(ENOUGH_CALLS);
        assertThat(asked).hasValue(ENOUGH_CALLS);

        // The caller sees what it saw before, only that nobody was asked
        assertThat(codeOf(this::askIdentity)).isEqualTo(Code.UNAVAILABLE);
        assertThat(asked).hasValue(ENOUGH_CALLS);
        assertThat(open("healthpack.identity.IdentityService")).isEqualTo(1);
    }

    @Test
    void otherServicesAreStillAsked() {
        answer = Status.UNAVAILABLE;
        ask(ENOUGH_CALLS);

        assertThat(PatientLookupServiceGrpc.newBlockingStub(channel).getPatient(GetPatientRequest.getDefaultInstance()))
                .isNotNull();
    }

    @Test
    void whenTheServiceIsBackItIsAskedAgain() {
        answer = Status.UNAVAILABLE;
        ask(ENOUGH_CALLS);
        answer = Status.OK;

        await().atMost(Duration.ofSeconds(5)).until(() -> codeOf(this::askIdentity) == Code.OK);
        ask(5);

        assertThat(asked).hasValueGreaterThanOrEqualTo(ENOUGH_CALLS + 6);
        assertThat(open("healthpack.identity.IdentityService")).isZero();
    }

    @ParameterizedTest
    @EnumSource(
            value = Code.class,
            names = {"NOT_FOUND", "INVALID_ARGUMENT", "INTERNAL", "CANCELLED"})
    void anAnswerIsNoOutage(Code code) {
        answer = code.toStatus();

        ask(2 * ENOUGH_CALLS);

        assertThat(asked).hasValue(2 * ENOUGH_CALLS);
    }

    @Test
    void aFewFailuresAmongManyAnswersChangeNothing() {
        ask(ENOUGH_CALLS);
        answer = Status.UNAVAILABLE;
        ask(ENOUGH_CALLS - 1);

        assertThat(asked).hasValue(2 * ENOUGH_CALLS - 1);
        assertThat(open("healthpack.identity.IdentityService")).isZero();
    }

    /** PostgreSQL takes Keycloak down with it. When both are back, the service has to be asked again. */
    @Test
    void aTokenThatIsMissingWhileTheBreakerTriesDoesNotBlockItForever() {
        answer = Status.UNAVAILABLE;
        ask(ENOUGH_CALLS);
        keycloakIsDown = true;
        // Until it is a trial call that fails without a token, and not the breaker that refuses
        await().atMost(Duration.ofSeconds(5)).until(() -> trials() > 0);
        ask(5);

        answer = Status.OK;
        keycloakIsDown = false;

        await().atMost(Duration.ofSeconds(5)).until(() -> codeOf(this::askIdentity) == Code.OK);
        for (int i = 0; i < 5; i++) {
            assertThat(codeOf(this::askIdentity)).isEqualTo(Code.OK);
        }
    }

    /** An answer of the assistant is written for minutes. It proves that the service is back when it begins. */
    @Test
    void longAnswersDoNotKeepOthersWaitingForTheResultOfTheTrial() {
        answer = Status.UNAVAILABLE;
        for (int i = 0; i < ENOUGH_CALLS; i++) {
            codeOf(this::beginToAskAssistant);
        }
        assertThat(codeOf(this::beginToAskAssistant)).isEqualTo(Code.UNAVAILABLE);
        answer = Status.OK;
        await().atMost(Duration.ofSeconds(5)).until(() -> codeOf(this::beginToAskAssistant) == Code.OK);

        for (int i = 0; i < 5; i++) {
            assertThat(codeOf(this::beginToAskAssistant)).isEqualTo(Code.OK);
        }
    }

    private String token() {
        if (keycloakIsDown) {
            tokensMissed.incrementAndGet();
            throw new IllegalStateException("Keycloak is down");
        }
        return "a-token";
    }

    private int trials() {
        codeOf(this::askIdentity);
        return tokensMissed.get();
    }

    private void ask(int times) {
        for (int i = 0; i < times; i++) {
            codeOf(this::askIdentity);
        }
    }

    private void askIdentity() {
        IdentityServiceGrpc.newBlockingStub(channel)
                .withDeadlineAfter(5, TimeUnit.SECONDS)
                .resolveSubject(ResolveSubjectRequest.getDefaultInstance());
    }

    /** Reads the first words. The rest never comes in this test. */
    private void beginToAskAssistant() {
        Iterator<AskEvent> events = AiAssistantServiceGrpc.newBlockingStub(channel).ask(AskRequest.getDefaultInstance());
        events.next();
    }

    private static Code codeOf(Runnable call) {
        try {
            call.run();
            return Code.OK;
        } catch (StatusRuntimeException e) {
            return e.getStatus().getCode();
        }
    }

    private double open(String service) {
        return meters.get("resilience4j.circuitbreaker.state")
                .tag("name", service)
                .tag("state", "open")
                .gauge()
                .value();
    }

    private class Identity extends IdentityServiceGrpc.IdentityServiceImplBase {

        @Override
        public void resolveSubject(ResolveSubjectRequest request, StreamObserver<ResolveSubjectResponse> observer) {
            asked.incrementAndGet();
            if (answer.isOk()) {
                observer.onNext(ResolveSubjectResponse.getDefaultInstance());
                observer.onCompleted();
            } else {
                observer.onError(answer.asRuntimeException());
            }
        }
    }

    private class Assistant extends AiAssistantServiceGrpc.AiAssistantServiceImplBase {

        @Override
        public void ask(AskRequest request, StreamObserver<AskEvent> observer) {
            if (answer.isOk()) {
                observer.onNext(AskEvent.getDefaultInstance());
            } else {
                observer.onError(answer.asRuntimeException());
            }
        }
    }

    private static class Patients extends PatientLookupServiceGrpc.PatientLookupServiceImplBase {

        @Override
        public void getPatient(GetPatientRequest request, StreamObserver<GetPatientResponse> observer) {
            observer.onNext(GetPatientResponse.getDefaultInstance());
            observer.onCompleted();
        }
    }
}
