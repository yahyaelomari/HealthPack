package com.yahyaelomari.healthpack.common.outbox;

import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/** Gives a service an {@link Outbox}. It is off by default, because the service needs the table for it. */
@AutoConfiguration(after = {JdbcClientAutoConfiguration.class, RabbitAutoConfiguration.class})
@ConditionalOnBooleanProperty("healthpack.outbox.enabled")
public class OutboxAutoConfiguration {

    @Bean
    Outbox outbox(JdbcClient jdbc, JsonMapper json) {
        return new Outbox(jdbc, json);
    }

    @Bean
    OutboxRelay outboxRelay(JdbcClient jdbc, CachingConnectionFactory connections, ApplicationContext context) {
        return new OutboxRelay(jdbc, new RabbitSender(connections, context));
    }

    @Bean
    OutboxAge outboxAge(JdbcClient jdbc) {
        return OutboxAge.ofMessages(jdbc);
    }
}
