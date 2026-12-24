package com.yahyaelomari.healthpack.ai.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * One database for the whole test run, and stand-ins for the other services, Voyage and Claude. No test ever calls the
 * internet. The container is never stopped here: Ryuk removes it at the end.
 */
public abstract class AbstractIntegrationTest {

    /** The image of development, because it has pgvector. */
    @ServiceConnection
    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    protected static final FakeVoyage VOYAGE = new FakeVoyage();
    protected static final FakeClaude CLAUDE = new FakeClaude();

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void addresses(DynamicPropertyRegistry properties) {
        properties.add("healthpack.ai.voyage.base-url", VOYAGE::url);
        properties.add("healthpack.ai.claude.base-url", CLAUDE::url);
        for (String service : new String[] {"identity", "patient", "document"}) {
            properties.add("spring.grpc.client.channel." + service + ".target", OtherServices::address);
        }
    }

    @BeforeEach
    void everythingWorksAgain() {
        OtherServices.startAll();
        VOYAGE.reset();
        CLAUDE.reset();
    }
}
