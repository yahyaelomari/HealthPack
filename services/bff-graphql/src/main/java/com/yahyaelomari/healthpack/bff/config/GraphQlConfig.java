package com.yahyaelomari.healthpack.bff.config;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import graphql.GraphQLContext;
import graphql.schema.Coercing;
import graphql.schema.GraphQLScalarType;
import io.micrometer.context.ContextRegistry;
import io.micrometer.context.integration.Slf4jThreadLocalAccessor;
import java.util.Locale;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.graphql.execution.RuntimeWiringConfigurer;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(QueryLimitProperties.class)
class GraphQlConfig {

    // Fields load on other threads than the one that took the request. Spring brings the login and the trace along, and
    // with this also the correlation ID
    static {
        ContextRegistry.getInstance().registerThreadLocalAccessor(new Slf4jThreadLocalAccessor(CorrelationId.LOG_KEY));
    }

    @Bean
    RuntimeWiringConfigurer scalars() {
        return wiring -> wiring.scalar(writtenAsText("DateTime"))
                .scalar(writtenAsText("Date"))
                .scalar(writtenAsText("Decimal"));
    }

    /** Only for answers. No argument has one of these types. */
    private static GraphQLScalarType writtenAsText(String name) {
        return GraphQLScalarType.newScalar()
                .name(name)
                .coercing(new Coercing<Object, String>() {
                    @Override
                    public String serialize(Object value, GraphQLContext context, Locale locale) {
                        return value.toString();
                    }
                })
                .build();
    }
}
