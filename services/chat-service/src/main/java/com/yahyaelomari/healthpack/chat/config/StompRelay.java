package com.yahyaelomari.healthpack.chat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Where RabbitMQ speaks STOMP. */
@ConfigurationProperties("healthpack.chat.stomp-relay")
record StompRelay(String host, int port, String login, String passcode) {}
