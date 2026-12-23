package com.yahyaelomari.healthpack.common.correlation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;
import org.springframework.grpc.client.GlobalClientInterceptor;
import org.springframework.grpc.server.GlobalServerInterceptor;

/** That a service gets all of it just by having healthpack-common on its classpath. */
class CorrelationIdAutoConfigurationTest {

    private static final AutoConfigurations COMMON = AutoConfigurations.of(CorrelationIdAutoConfiguration.class);

    @Test
    void aRestServiceGetsTheFilterAheadOfSecurity() {
        new WebApplicationContextRunner().withConfiguration(COMMON).run(context -> {
            FilterRegistrationBean<?> filter = context.getBean(FilterRegistrationBean.class);
            assertThat(filter.getFilter()).isInstanceOf(CorrelationIdFilter.class);
            assertThat(filter.getOrder()).isEqualTo(Ordered.HIGHEST_PRECEDENCE);
        });
    }

    @Test
    void grpcCallsCarryItInBothDirections() {
        new ApplicationContextRunner().withConfiguration(COMMON).run(context -> {
            assertThat(context.getBeansWithAnnotation(GlobalClientInterceptor.class)
                            .values())
                    .hasOnlyElementsOfType(CorrelationIdClientInterceptor.class)
                    .hasSize(1);
            assertThat(context.getBeansWithAnnotation(GlobalServerInterceptor.class)
                            .values())
                    .hasOnlyElementsOfType(CorrelationIdServerInterceptor.class)
                    .hasSize(1);
            assertThat(context).doesNotHaveBean(FilterRegistrationBean.class);
        });
    }
}
