package com.yahyaelomari.healthpack.common.security;

import com.yahyaelomari.healthpack.proto.identity.IdentityServiceGrpc;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.grpc.client.GrpcChannelFactory;

/** Gives {@link PatientAccess} to every service that names the "identity" gRPC channel in its properties. */
@AutoConfiguration
@ConditionalOnClass({IdentityServiceGrpc.class, GrpcChannelFactory.class})
@ConditionalOnProperty("spring.grpc.client.channel.identity.target")
public class PatientAccessAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    LinkedPatientLookup linkedPatientLookup(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.identity.deadline:2s}") Duration deadline) {
        return new IdentityClient(channels.createChannel("identity"), deadline);
    }

    @Bean
    @ConditionalOnMissingBean
    PatientAccess patientAccess(LinkedPatientLookup lookup) {
        return new PatientAccess(lookup);
    }
}
