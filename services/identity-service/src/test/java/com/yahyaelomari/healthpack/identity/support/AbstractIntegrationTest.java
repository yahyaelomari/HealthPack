package com.yahyaelomari.healthpack.identity.support;

import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Base class for any test that needs a real Postgres.
 *
 * <p>{@code @ServiceConnection} wires the container's JDBC URL, username and
 * password into Spring's {@code DataSource} automatically — no manual
 * {@code @DynamicPropertySource} needed. The container starts once, in the
 * static block, and nothing stops it: {@code @Testcontainers} would restart it on
 * a new port for each test class while Spring's cached context kept the old one.
 */
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    static {
        POSTGRES.start();
    }
}
