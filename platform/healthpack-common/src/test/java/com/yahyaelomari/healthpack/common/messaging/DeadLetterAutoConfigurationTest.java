package com.yahyaelomari.healthpack.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.QueueInformation;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class DeadLetterAutoConfigurationTest {

    private final AmqpAdmin rabbit = mock(AmqpAdmin.class);
    private final MeterRegistry meters = new SimpleMeterRegistry();
    private final ApplicationContextRunner service = new ApplicationContextRunner()
            .withBean(AmqpAdmin.class, () -> rabbit)
            .withConfiguration(AutoConfigurations.of(DeadLetterAutoConfiguration.class));

    @Test
    void commandsThatNobodyCouldCarryOutAreCounted() {
        service.withPropertyValues("healthpack.dead-letter-queue=notify.send.dead")
                .run(context -> {
                    context.getBean(MeterBinder.class).bindTo(meters);
                    Gauge dead = meters.get("healthpack.dead.letters")
                            .tag("queue", "notify.send.dead")
                            .gauge();
                    assertThat(dead.value()).isNaN(); // nobody has made the queue yet

                    when(rabbit.getQueueInfo("notify.send.dead"))
                            .thenReturn(new QueueInformation("notify.send.dead", 3, 0));
                    assertThat(dead.value()).isEqualTo(3);
                });
    }

    @Test
    void aServiceWithoutSuchAQueueReportsNothing() {
        service.run(context -> assertThat(context).doesNotHaveBean(MeterBinder.class));
    }
}
