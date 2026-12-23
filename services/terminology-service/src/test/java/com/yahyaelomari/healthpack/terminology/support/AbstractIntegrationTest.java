package com.yahyaelomari.healthpack.terminology.support;

import com.redis.testcontainers.RedisContainer;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;

/** One database and one Redis for the whole test run. Never stopped here: Ryuk removes them at the end. */
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @ServiceConnection
    protected static final RedisContainer REDIS = new RedisContainer("redis:8-alpine");

    static {
        POSTGRES.start();
        REDIS.start();
    }
}
