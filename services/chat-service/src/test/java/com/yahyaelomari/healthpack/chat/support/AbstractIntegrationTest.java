package com.yahyaelomari.healthpack.chat.support;

import com.redis.testcontainers.RedisContainer;
import com.yahyaelomari.healthpack.chat.ChatServiceApplication;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.utility.MountableFile;

/**
 * One database, one Redis, one RabbitMQ and one stand-in for the other services, for the whole test run. Never stopped
 * here: Ryuk removes the containers at the end.
 */
public abstract class AbstractIntegrationTest {

    protected static final int STOMP = 61613;

    @ServiceConnection
    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @ServiceConnection
    protected static final RedisContainer REDIS = new RedisContainer("redis:8-alpine");

    /** With the plugins that it has in development. */
    @ServiceConnection
    protected static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:4-management-alpine")
            .withCopyFileToContainer(
                    MountableFile.forHostPath("../../infra/rabbitmq/enabled_plugins", 0644),
                    "/etc/rabbitmq/enabled_plugins");

    static {
        RABBIT.addExposedPort(STOMP);
        POSTGRES.start();
        REDIS.start();
        RABBIT.start();
    }

    @DynamicPropertySource
    static void addresses(DynamicPropertyRegistry properties) {
        properties.add("healthpack.chat.stomp-relay.host", RABBIT::getHost);
        properties.add("healthpack.chat.stomp-relay.port", () -> RABBIT.getMappedPort(STOMP));
        properties.add("healthpack.chat.stomp-relay.login", RABBIT::getAdminUsername);
        properties.add("healthpack.chat.stomp-relay.passcode", RABBIT::getAdminPassword);
        for (String service : new String[] {"identity", "patient", "scheduling", "ai"}) {
            properties.add("spring.grpc.client.channel." + service + ".target", OtherServices::target);
        }
    }

    /**
     * Starts one more copy of the service, as a second server would. Close it at the end.
     *
     * @param different settings that this copy doesn't share with the first one
     */
    protected static ConfigurableApplicationContext startCopy(Map<String, Object> different) {
        Map<String, Object> settings = new HashMap<>();
        settings.put("server.port", 0);
        settings.put("spring.datasource.url", POSTGRES.getJdbcUrl());
        settings.put("spring.datasource.username", POSTGRES.getUsername());
        settings.put("spring.datasource.password", POSTGRES.getPassword());
        settings.put("spring.data.redis.host", REDIS.getHost());
        settings.put("spring.data.redis.port", REDIS.getFirstMappedPort());
        settings.put("spring.rabbitmq.host", RABBIT.getHost());
        settings.put("spring.rabbitmq.port", RABBIT.getAmqpPort());
        settings.put("spring.rabbitmq.username", RABBIT.getAdminUsername());
        settings.put("spring.rabbitmq.password", RABBIT.getAdminPassword());
        addresses((name, value) -> settings.put(name, value.get()));
        settings.putAll(different);
        return new SpringApplicationBuilder(ChatServiceApplication.class)
                .run(settings.entrySet().stream()
                        .map(setting -> "--" + setting.getKey() + "=" + setting.getValue())
                        .toArray(String[]::new));
    }

    protected static int portOf(ConfigurableApplicationContext copy) {
        return ((WebServerApplicationContext) copy).getWebServer().getPort();
    }
}
