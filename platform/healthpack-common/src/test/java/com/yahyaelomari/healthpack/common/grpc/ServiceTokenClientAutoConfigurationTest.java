package com.yahyaelomari.healthpack.common.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.grpc.client.GlobalClientInterceptor;
import org.springframework.grpc.client.interceptor.security.BearerTokenAuthenticationInterceptor;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

/** ServiceTokensTest covers getting the token itself. */
class ServiceTokenClientAutoConfigurationTest {

    private final ApplicationContextRunner service = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ServiceTokenClientAutoConfiguration.class))
            // A running service has this, and it is what reads "2s" as a duration
            .withInitializer(context ->
                    context.getBeanFactory().setConversionService(ApplicationConversionService.getSharedInstance()))
            .withBean(ClientRegistrationRepository.class, () -> mock(ClientRegistrationRepository.class))
            .withBean(OAuth2AuthorizedClientService.class, () -> mock(OAuth2AuthorizedClientService.class));

    @Test
    void aServiceWithTheHealthpackClientSendsItsTokenOnEveryCall() {
        service.withPropertyValues("spring.security.oauth2.client.registration.healthpack.client-id=x")
                .run(context -> assertThat(context.getBeansWithAnnotation(GlobalClientInterceptor.class)
                                .values())
                        .singleElement()
                        .isInstanceOf(BearerTokenAuthenticationInterceptor.class));
    }

    @Test
    void aServiceWithoutItSendsNone() {
        service.run(context -> assertThat(context).doesNotHaveBean(BearerTokenAuthenticationInterceptor.class));
    }
}
