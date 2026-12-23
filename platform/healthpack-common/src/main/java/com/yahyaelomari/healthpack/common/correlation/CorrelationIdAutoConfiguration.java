package com.yahyaelomari.healthpack.common.correlation;

import io.grpc.ClientInterceptor;
import io.grpc.ServerInterceptor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.grpc.client.GlobalClientInterceptor;
import org.springframework.grpc.server.GlobalServerInterceptor;
import org.springframework.web.filter.OncePerRequestFilter;

/** Carries the correlation ID through whichever of REST, gRPC client and gRPC server a service has. */
@AutoConfiguration
public class CorrelationIdAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({OncePerRequestFilter.class, FilterRegistrationBean.class})
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    static class Rest {

        @Bean
        FilterRegistrationBean<CorrelationIdFilter> correlationIdFilter() {
            FilterRegistrationBean<CorrelationIdFilter> filter =
                    new FilterRegistrationBean<>(new CorrelationIdFilter());
            filter.setOrder(Ordered.HIGHEST_PRECEDENCE); // before Spring Security
            return filter;
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({ClientInterceptor.class, GlobalClientInterceptor.class})
    static class GrpcClient {

        @Bean
        @GlobalClientInterceptor
        ClientInterceptor correlationIdClientInterceptor() {
            return new CorrelationIdClientInterceptor();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({ServerInterceptor.class, GlobalServerInterceptor.class})
    static class GrpcServer {

        @Bean
        @GlobalServerInterceptor
        @Order(Ordered.HIGHEST_PRECEDENCE) // before the token check, so a refused call has an ID too
        ServerInterceptor correlationIdServerInterceptor() {
            return new CorrelationIdServerInterceptor();
        }
    }
}
