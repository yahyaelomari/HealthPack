package com.yahyaelomari.healthpack.document.config;

import java.time.Duration;
import java.util.stream.Stream;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * The queues this service owns. A command that failed waits in a queue nobody listens to. When its time is
 * up, RabbitMQ itself puts it back into the first queue, so waiting costs no thread and survives a restart.
 */
@Configuration
@EnableConfigurationProperties(RenderProperties.class)
public class RabbitConfig {

    /** Commands to make a document. The other services write here, through their outbox. */
    public static final String RENDER = "pdf.render";

    /** Commands nobody could carry out. */
    public static final String DEAD = "pdf.render.dead";

    /** The delay is in the name: RabbitMQ refuses to change it on a queue that exists. */
    public static String waitingQueue(Duration delay) {
        return "pdf.render.wait-" + delay.toMillis() + "ms";
    }

    @Bean
    Declarables renderQueues(RenderProperties settings) {
        Queue render = QueueBuilder.durable(RENDER)
                .deadLetterExchange("")
                .deadLetterRoutingKey(DEAD)
                .build();
        Stream<Queue> waiting = settings.retryDelays().stream()
                .distinct()
                .map(delay -> QueueBuilder.durable(waitingQueue(delay))
                        .ttl(Math.toIntExact(delay.toMillis()))
                        .deadLetterExchange("")
                        .deadLetterRoutingKey(RENDER)
                        .build());
        return new Declarables(
                Stream.concat(Stream.of(render, QueueBuilder.durable(DEAD).build()), waiting)
                        .toList());
    }

    @Bean
    MessageConverter jsonMessages(JsonMapper json) {
        return new JacksonJsonMessageConverter(json);
    }
}
