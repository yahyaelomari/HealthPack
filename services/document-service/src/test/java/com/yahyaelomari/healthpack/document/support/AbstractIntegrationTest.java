package com.yahyaelomari.healthpack.document.support;

import java.util.function.Supplier;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/** One database and one object storage for the whole test run. Never stopped here: Ryuk removes them at the end. */
public abstract class AbstractIntegrationTest {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    // The image that infra/docker-compose.yml runs, with the default login of application.properties
    static final GenericContainer<?> MINIO = new GenericContainer<>("bitnamilegacy/minio:latest")
            .withEnv("MINIO_ROOT_USER", "healthpack")
            .withEnv("MINIO_ROOT_PASSWORD", "healthpack-secret")
            .withExposedPorts(9000)
            .waitingFor(Wait.forHttp("/minio/health/ready").forPort(9000));

    static {
        POSTGRES.start();
        MINIO.start();
    }

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry properties) {
        Supplier<Object> address = () -> "http://" + MINIO.getHost() + ":" + MINIO.getMappedPort(9000);
        properties.add("healthpack.storage.endpoint", address);
        properties.add("healthpack.storage.public-endpoint", address);
    }
}
