package com.yahyaelomari.healthpack.common.terminology;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.grpc.ManagedChannel;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.grpc.client.GrpcChannelFactory;

class CodeLookupAutoConfigurationTest {

    private final ApplicationContextRunner service = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(CodeLookupAutoConfiguration.class))
            // A running service has this, and it is what reads "2s" as a duration
            .withInitializer(context ->
                    context.getBeanFactory().setConversionService(ApplicationConversionService.getSharedInstance()))
            .withBean(GrpcChannelFactory.class, () -> {
                GrpcChannelFactory channels = mock(GrpcChannelFactory.class);
                when(channels.createChannel(anyString())).thenReturn(mock(ManagedChannel.class));
                return channels;
            });

    @Test
    void aServiceThatNamesTheTerminologyChannelCanLookUpCodes() {
        service.withPropertyValues("spring.grpc.client.channel.terminology.target=static://localhost:9508")
                .run(context -> assertThat(context).hasSingleBean(CodeLookup.class));
    }

    @Test
    void aServiceThatDoesNotGetsNothing() {
        service.run(context -> assertThat(context).doesNotHaveBean(CodeLookup.class));
    }
}
