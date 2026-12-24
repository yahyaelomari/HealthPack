package com.yahyaelomari.healthpack.audit.config;

import com.yahyaelomari.healthpack.audit.domain.ChainHash;
import java.time.Clock;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

@Slf4j
@Configuration
@EnableConfigurationProperties(AuditProperties.class)
public class AuditConfig {

    @Bean
    ChainHash chainHash(AuditProperties settings) {
        return new ChainHash(settings.key());
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /**
     * Tries again until it works, for example when the database is back. Spring's own handler gives up after ten
     * tries and goes on with the next message, and an audit log with holes is worse than one that is late.
     */
    @Bean
    DefaultErrorHandler neverSkip() {
        ExponentialBackOff wait = new ExponentialBackOff(Duration.ofSeconds(1).toMillis(), 2);
        wait.setMaxInterval(Duration.ofSeconds(30).toMillis());
        DefaultErrorHandler handler = new DefaultErrorHandler(wait);
        handler.setRetryListeners((message, problem, attempt) -> log.warn(
                "Message {} in partition {} of {} could not be recorded, attempt {}: {}",
                message.offset(),
                message.partition(),
                message.topic(),
                attempt,
                NestedExceptionUtils.getMostSpecificCause(problem).toString()));
        return handler;
    }
}
