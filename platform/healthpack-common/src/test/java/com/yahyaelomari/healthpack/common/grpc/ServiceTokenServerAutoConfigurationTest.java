package com.yahyaelomari.healthpack.common.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectRequest;
import com.yahyaelomari.healthpack.proto.identity.ResolveSubjectResponse;
import io.grpc.CallOptions;
import io.grpc.ClientInterceptor;
import io.grpc.ClientInterceptors;
import io.grpc.ManagedChannel;
import io.grpc.MethodDescriptor;
import io.grpc.Server;
import io.grpc.ServerServiceDefinition;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.ClientCalls;
import io.grpc.stub.ServerCalls;
import io.grpc.stub.StreamObserver;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.grpc.client.interceptor.security.BearerTokenAuthenticationInterceptor;
import org.springframework.grpc.server.exception.GrpcExceptionHandlerInterceptor;
import org.springframework.grpc.server.security.AuthenticationProcessInterceptor;
import org.springframework.grpc.server.security.GrpcSecurity;
import org.springframework.grpc.server.security.SecurityGrpcExceptionHandler;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.authentication.builders.AuthenticationManagerBuilder;
import org.springframework.security.config.annotation.authentication.configuration.EnableGlobalAuthentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/** Who gets through to a gRPC server, over real calls to one in this process. */
class ServiceTokenServerAutoConfigurationTest {

    private static final MethodDescriptor<ResolveSubjectRequest, ResolveSubjectResponse> RESOLVE =
            IdentityServiceGrpc.getResolveSubjectMethod();
    private static final MethodDescriptor<ResolveSubjectRequest, ResolveSubjectResponse> HEALTH =
            RESOLVE.toBuilder().setFullMethodName("grpc.health.v1.Health/Check").build();

    @Configuration
    @EnableGlobalAuthentication
    static class GrpcServerService {

        @Bean
        static GrpcSecurity grpcSecurity(
                ObjectPostProcessor<Object> postProcessor,
                AuthenticationManagerBuilder builder,
                ApplicationContext ctx) {
            return new GrpcSecurity(postProcessor, builder, ctx);
        }

        // The token's text is the role it carries
        @Bean
        static JwtDecoder jwtDecoder() {
            return token -> Jwt.withTokenValue(token)
                    .header("alg", "none")
                    .subject("someone")
                    .claim("realm_access", Map.of("roles", List.of(token)))
                    .build();
        }
    }

    private AnnotationConfigApplicationContext context;
    private Server server;
    private ManagedChannel channel;

    @BeforeEach
    void start() throws Exception {
        // In this order, as in a running service: the auto-configuration looks for a GrpcSecurity bean
        context = new AnnotationConfigApplicationContext(
                GrpcServerService.class, ServiceTokenServerAutoConfiguration.class);
        String name = UUID.randomUUID().toString();
        server = InProcessServerBuilder.forName(name)
                .addService(ServerServiceDefinition.builder(IdentityServiceGrpc.SERVICE_NAME)
                        .addMethod(RESOLVE, ServerCalls.asyncUnaryCall(ServiceTokenServerAutoConfigurationTest::answer))
                        .build())
                .addService(ServerServiceDefinition.builder("grpc.health.v1.Health")
                        .addMethod(HEALTH, ServerCalls.asyncUnaryCall(ServiceTokenServerAutoConfigurationTest::answer))
                        .build())
                .intercept(context.getBean(AuthenticationProcessInterceptor.class))
                // Added last, so it runs first and turns a refusal into a status
                .intercept(new GrpcExceptionHandlerInterceptor(new SecurityGrpcExceptionHandler()))
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).build();
    }

    @AfterEach
    void stop() {
        channel.shutdownNow();
        server.shutdownNow();
        context.close();
    }

    @Test
    void anotherServiceGetsThrough() {
        assertThat(call(RESOLVE, new BearerTokenAuthenticationInterceptor("SERVICE")))
                .isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATIENT", "PRACTITIONER", "ADMIN"})
    void aPersonIsRefusedAnAdminIncluded(String role) {
        assertRefused(Status.Code.PERMISSION_DENIED, new BearerTokenAuthenticationInterceptor(role));
    }

    @Test
    void aCallWithoutATokenIsRefused() {
        assertRefused(Status.Code.UNAUTHENTICATED);
    }

    @Test
    void theHealthCheckNeedsNoToken() {
        assertThat(call(HEALTH)).isNotNull();
    }

    private void assertRefused(Status.Code expected, ClientInterceptor... interceptors) {
        assertThatThrownBy(() -> call(RESOLVE, interceptors))
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        ex -> assertThat(ex.getStatus().getCode()).isEqualTo(expected));
    }

    private ResolveSubjectResponse call(
            MethodDescriptor<ResolveSubjectRequest, ResolveSubjectResponse> method, ClientInterceptor... interceptors) {
        return ClientCalls.blockingUnaryCall(
                ClientInterceptors.intercept(channel, interceptors),
                method,
                CallOptions.DEFAULT.withDeadlineAfter(5, TimeUnit.SECONDS),
                ResolveSubjectRequest.getDefaultInstance());
    }

    private static void answer(ResolveSubjectRequest request, StreamObserver<ResolveSubjectResponse> observer) {
        observer.onNext(ResolveSubjectResponse.getDefaultInstance());
        observer.onCompleted();
    }
}
