package com.yahyaelomari.healthpack.common.kafka;

import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * What happens when a Kafka listener fails: it gets the same message again until it works, for example when the database
 * is back. Spring's own handler gives up after ten tries and goes on with the next message, and then a fact is lost.
 *
 * <p>So a listener must pass over by itself what can never work, such as a message it can't read. {@link FactReader}
 * does that. Otherwise that one message holds up all the others behind it.
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(DefaultErrorHandler.class)
public class KafkaListenerAutoConfiguration {

    @Bean
    FactReader factReader() {
        return new FactReader();
    }

    @Bean
    @ConditionalOnMissingBean(CommonErrorHandler.class)
    DefaultErrorHandler neverSkip() {
        ExponentialBackOff wait = new ExponentialBackOff(Duration.ofSeconds(1).toMillis(), 2);
        wait.setMaxInterval(Duration.ofSeconds(30).toMillis());
        DefaultErrorHandler handler = new DefaultErrorHandler(wait);
        // Where it is and not what it says, because this is a log
        handler.setRetryListeners((message, problem, attempt) -> log.warn(
                "Message {} in partition {} of {} could not be handled, attempt {}: {}",
                message.offset(),
                message.partition(),
                message.topic(),
                attempt,
                NestedExceptionUtils.getMostSpecificCause(problem).toString()));
        return handler;
    }
}
