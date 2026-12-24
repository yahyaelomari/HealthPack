package com.yahyaelomari.healthpack.common.messaging;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/** Reports how many commands a service gave up on, so that a person looks at them. */
@AutoConfiguration(after = RabbitAutoConfiguration.class)
@ConditionalOnClass(AmqpAdmin.class)
@ConditionalOnProperty("healthpack.dead-letter-queue")
public class DeadLetterAutoConfiguration {

    @Bean
    MeterBinder deadLetters(AmqpAdmin rabbit, @Value("${healthpack.dead-letter-queue}") String queue) {
        return registry -> Gauge.builder("healthpack.dead.letters", rabbit, admin -> waitingIn(queue, admin))
                .description("Commands nobody could carry out")
                .tag("queue", queue)
                .register(registry);
    }

    /** Not a number while the queue doesn't exist yet, because zero would say that all is well. */
    private static double waitingIn(String queue, AmqpAdmin admin) {
        QueueInformation found = admin.getQueueInfo(queue);
        return found == null ? Double.NaN : found.getMessageCount();
    }
}
