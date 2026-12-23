package com.yahyaelomari.healthpack.common.encounter;

import com.yahyaelomari.healthpack.proto.encounter.EncounterLookupServiceGrpc;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.grpc.client.GrpcChannelFactory;

/** Gives {@link VisitLookup} to every service that names the "clinical" gRPC channel in its properties. */
@AutoConfiguration
@ConditionalOnClass({EncounterLookupServiceGrpc.class, GrpcChannelFactory.class})
@ConditionalOnProperty("spring.grpc.client.channel.clinical.target")
public class VisitLookupAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    VisitLookup visitLookup(
            GrpcChannelFactory channels, @Value("${healthpack.grpc.clinical.deadline:2s}") Duration deadline) {
        return new VisitLookup(channels.createChannel("clinical"), deadline);
    }
}
