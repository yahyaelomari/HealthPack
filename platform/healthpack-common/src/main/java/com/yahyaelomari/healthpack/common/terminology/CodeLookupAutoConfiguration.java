package com.yahyaelomari.healthpack.common.terminology;

import com.yahyaelomari.healthpack.proto.terminology.TerminologyServiceGrpc;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.grpc.client.GrpcChannelFactory;

/** Gives {@link CodeLookup} to every service that names the "terminology" gRPC channel in its properties. */
@AutoConfiguration
@ConditionalOnClass({TerminologyServiceGrpc.class, GrpcChannelFactory.class})
@ConditionalOnProperty("spring.grpc.client.channel.terminology.target")
public class CodeLookupAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    CodeLookup codeLookup(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.terminology.deadline:2s}") Duration deadline) {
        return new CodeLookup(channels.createChannel("terminology"), deadline);
    }
}
