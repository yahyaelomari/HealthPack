package com.yahyaelomari.healthpack.common.vault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.health.registry.HealthContributorRegistry;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/** A small service and a real Vault, with the environment variables of infra/production/vault.compose.yaml. */
@ExtendWith(OutputCaptureExtension.class)
class VaultSecretsTest {

    // Started once and never stopped here: Ryuk removes it when the test run ends.
    private static final GenericContainer<?> VAULT = vault();

    /** What every service of the project says about a password: the one for development is known to everyone. */
    private static final String FOR_DEVELOPMENT = "known-to-everyone";

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class})
    static class Service {}

    @TempDir
    private Path files;

    /** The same rights as setup.sh gives: each role reads its own path, and nothing else. */
    @BeforeAll
    static void vaultWithTwoServices() {
        VAULT.start();
        run(VAULT, """
                vault secrets enable -path=healthpack -version=2 kv
                vault auth enable approle
                for service in patient-service audit-service; do
                  echo "path \\"healthpack/data/$service\\" { capabilities = [\\"read\\"] }" | vault policy write $service -
                  vault write auth/approle/role/$service token_policies=$service token_no_default_policy=true token_ttl=1m
                  vault write auth/approle/role/$service/role-id role_id=$service
                done
                vault kv put -mount=healthpack patient-service DB_PASSWORD=only-for-patient-service
                """);
    }

    @ParameterizedTest
    @EnumSource(names = {"SERVLET", "REACTIVE"})
    void aServiceReadsItsOwnSecretsAndKeepsNothingOfVault(WebApplicationType type) throws IOException {
        try (ConfigurableApplicationContext service = start(type, patientService())) {
            assertThat(service.getEnvironment().getProperty("spring.datasource.password"))
                    .isEqualTo("only-for-patient-service");
            assertThat(service.getBean(HealthContributorRegistry.class).getContributor("vault"))
                    .isNull();
        }
    }

    @ParameterizedTest
    @EnumSource(names = {"SERVLET", "REACTIVE"})
    void withoutASettingNobodyAsksVault(WebApplicationType type) throws IOException {
        AtomicInteger questions = new AtomicInteger();
        HttpServer listening = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        listening.createContext("/", exchange -> {
            questions.incrementAndGet();
            exchange.close();
        });
        listening.start();
        // Even with an address: only the import makes a service ask
        String address = "http://localhost:" + listening.getAddress().getPort();

        try (ConfigurableApplicationContext service = start(type, Map.of("SPRING_CLOUD_VAULT_URI", address))) {
            assertThat(service.getEnvironment().getProperty("spring.datasource.password"))
                    .isEqualTo(FOR_DEVELOPMENT);
            assertThat(service.getBeanDefinitionNames())
                    .extracting(service::getType)
                    .noneMatch(bean ->
                            bean != null && bean.getName().matches("org\\.springframework\\.(cloud\\.)?vault.*"));
            assertThat(service.getBean(HealthContributorRegistry.class).getContributor("vault"))
                    .isNull();
            assertThat(questions).hasValue(0);
        } finally {
            listening.stop(0);
        }
    }

    @Test
    void theSecretsOfAnotherServiceAreRefused(CapturedOutput output) throws IOException {
        Map<String, Object> variables = patientService();
        variables.put("SPRING_CLOUD_VAULT_APP_ROLE_ROLE_ID", "audit-service");
        variables.put("HEALTHPACK_VAULT_SECRET_ID_FILE", file(secretIdOf("audit-service")));

        assertDoesNotStart(variables);

        assertThat(output)
                .contains("Status 403 Forbidden", "permission denied")
                .contains("A service may only read its own path");
    }

    @Test
    void aWrongSecretIdStopsTheStart(CapturedOutput output) throws IOException {
        String wrong = UUID.randomUUID().toString();
        Map<String, Object> variables = patientService();
        variables.put("HEALTHPACK_VAULT_SECRET_ID_FILE", file(wrong));

        assertDoesNotStart(variables);

        assertThat(output)
                .contains("Cannot login using AppRole: invalid role or secret ID", "setup.sh makes a new one")
                .doesNotContain(wrong);
    }

    @Test
    void aVaultThatDoesNotAnswerStopsTheStart(CapturedOutput output) throws IOException {
        Map<String, Object> variables = patientService();
        variables.put("SPRING_CLOUD_VAULT_URI", "http://localhost:1");

        assertDoesNotStart(variables);

        assertThat(output).contains("APPLICATION FAILED TO START", "Vault doesn't answer: start its container");
    }

    @Test
    void aSealedVaultStopsTheStart(CapturedOutput output) throws IOException {
        try (GenericContainer<?> sealed = vault()) {
            sealed.start();
            run(sealed, "vault operator seal");
            Map<String, Object> variables = patientService();
            variables.put("SPRING_CLOUD_VAULT_URI", addressOf(sealed));

            assertDoesNotStart(variables);
        }

        assertThat(output).contains("Vault is sealed", "setup.sh unseal opens it");
    }

    @Test
    void aSecretThatVaultDoesNotHaveStopsTheStart(CapturedOutput output) throws IOException {
        Map<String, Object> variables = patientService();
        variables.put("HEALTHPACK_VAULT_SECRETS", "DB_PASSWORD,SERVICE_CLIENT_SECRET");

        assertDoesNotStart(variables);

        assertThat(output).contains("Vault has no SERVICE_CLIENT_SECRET for this service");
    }

    @Test
    void anEmptyPathStopsTheStart(CapturedOutput output) throws IOException {
        Map<String, Object> variables = patientService();
        variables.put("SPRING_CONFIG_IMPORT", "vault://healthpack/audit-service");
        variables.put("SPRING_CLOUD_VAULT_APP_ROLE_ROLE_ID", "audit-service");
        variables.put("HEALTHPACK_VAULT_SECRET_ID_FILE", file(secretIdOf("audit-service")));

        assertDoesNotStart(variables);

        assertThat(output).contains("Vault has no DB_PASSWORD for this service");
    }

    @Test
    void aServiceMustSayWhichSecretsItNeeds(CapturedOutput output) throws IOException {
        Map<String, Object> variables = patientService();
        variables.remove("HEALTHPACK_VAULT_SECRETS");

        assertDoesNotStart(variables);

        assertThat(output).contains("Name them in HEALTHPACK_VAULT_SECRETS");
    }

    @Test
    void aMissingSecretIdStopsTheStart(CapturedOutput output) throws IOException {
        Map<String, Object> variables = patientService();
        variables.put(
                "HEALTHPACK_VAULT_SECRET_ID_FILE", files.resolve("nothing-here").toString());

        assertDoesNotStart(variables);

        assertThat(output).contains("The secret ID for Vault can't be read from " + files.resolve("nothing-here"));
    }

    private Map<String, Object> patientService() throws IOException {
        return new HashMap<>(Map.of(
                "SPRING_CONFIG_IMPORT", "vault://healthpack/patient-service",
                "SPRING_CLOUD_VAULT_URI", addressOf(VAULT),
                "SPRING_CLOUD_VAULT_APP_ROLE_ROLE_ID", "patient-service",
                "HEALTHPACK_VAULT_SECRET_ID_FILE", file(secretIdOf("patient-service")),
                "HEALTHPACK_VAULT_SECRETS", "DB_PASSWORD"));
    }

    private static void assertDoesNotStart(Map<String, Object> variables) {
        ThrowingCallable start = () -> start(WebApplicationType.NONE, variables);
        assertThatThrownBy(start).isInstanceOf(RuntimeException.class);
    }

    private static ConfigurableApplicationContext start(WebApplicationType type, Map<String, Object> variables) {
        StandardEnvironment environment = new StandardEnvironment();
        String variablesOfThisComputer = StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME;
        environment
                .getPropertySources()
                .replace(
                        variablesOfThisComputer,
                        new SystemEnvironmentPropertySource(variablesOfThisComputer, variables));
        return new SpringApplicationBuilder(Service.class)
                .web(type)
                .environment(environment)
                .properties(
                        "server.port=0",
                        "spring.datasource.password=${DB_PASSWORD:" + FOR_DEVELOPMENT + "}",
                        "spring.main.banner-mode=off")
                .run();
    }

    private String file(String content) throws IOException {
        return Files.writeString(files.resolve(UUID.randomUUID().toString()), content + "\n")
                .toString();
    }

    private static GenericContainer<?> vault() {
        String rootToken = UUID.randomUUID().toString();
        return new GenericContainer<>("hashicorp/vault:2.2.3")
                .withEnv("VAULT_DEV_ROOT_TOKEN_ID", rootToken)
                .withEnv("VAULT_TOKEN", rootToken)
                .withEnv("VAULT_ADDR", "http://127.0.0.1:8200")
                .withExposedPorts(8200)
                .waitingFor(Wait.forHttp("/v1/sys/health"));
    }

    private static String addressOf(GenericContainer<?> vault) {
        return "http://" + vault.getHost() + ":" + vault.getMappedPort(8200);
    }

    private static String secretIdOf(String service) {
        return run(VAULT, "vault write -f -field=secret_id auth/approle/role/" + service + "/secret-id");
    }

    private static String run(GenericContainer<?> vault, String commands) {
        try {
            ExecResult result = vault.execInContainer("sh", "-ec", commands);
            assertThat(result.getExitCode()).as(result.getStderr()).isZero();
            return result.getStdout().strip();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
