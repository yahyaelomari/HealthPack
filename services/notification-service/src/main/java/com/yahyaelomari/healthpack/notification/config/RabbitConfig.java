package com.yahyaelomari.healthpack.notification.config;

import java.util.List;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConversionException;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.amqp.autoconfigure.RabbitListenerRetrySettingsCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** The queues this service owns. It creates them when it starts, so senders don't have to. */
@Configuration
public class RabbitConfig {

    /** Commands to send something. The other services write here, through their outbox. */
    public static final String SEND = "notify.send";

    /** Commands nobody could carry out. */
    public static final String DEAD = "notify.send.dead";

    @Bean
    Queue sendQueue() {
        return QueueBuilder.durable(SEND)
                .deadLetterExchange("")
                .deadLetterRoutingKey(DEAD)
                .build();
    }

    @Bean
    Queue deadQueue() {
        return QueueBuilder.durable(DEAD).build();
    }

    @Bean
    MessageConverter jsonMessages(JsonMapper json) {
        return new JacksonJsonMessageConverter(json);
    }

    /** A command that can't be read won't be readable in a few seconds either, and others are waiting. */
    @Bean
    RabbitListenerRetrySettingsCustomizer noRetryForUnreadableCommands() {
        return retries -> retries.setExceptionExcludes(List.of(MessageConversionException.class));
    }
}
