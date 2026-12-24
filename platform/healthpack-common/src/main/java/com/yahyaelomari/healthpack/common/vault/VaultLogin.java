package com.yahyaelomari.healthpack.common.vault;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.diagnostics.FailureAnalyzedException;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * How a service logs in to Vault, the same for all of them. Vault is only asked when the environment says
 * {@code SPRING_CONFIG_IMPORT=vault://...}: without that, nobody reads these settings and nothing is contacted.
 */
class VaultLogin implements EnvironmentPostProcessor, Ordered {

    /** A file and not a variable: {@code docker inspect} and every child process show the variables of a container. */
    static final String SECRET_ID_FILE = "healthpack.vault.secret-id-file";

    /** Just before Spring Boot follows {@code spring.config.import}, which is when Vault is asked. */
    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER - 1;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Map<String, Object> settings = new HashMap<>();
        settings.put("spring.cloud.vault.authentication", "APPROLE");
        // Without this, a service that gets no answer goes on with the passwords for development
        settings.put("spring.cloud.vault.fail-fast", true);
        // Secrets are read once, at the start. So nothing renews the token, and it is worthless a minute later
        settings.put("spring.cloud.vault.session.lifecycle.enabled", false);
        settings.put("spring.cloud.vault.config.lifecycle.enabled", false);
        // The same client in every service, the reactive gateway included
        settings.put("spring.cloud.vault.reactive.enabled", false);
        String file = environment.getProperty(SECRET_ID_FILE);
        if (file != null) {
            settings.put("spring.cloud.vault.app-role.secret-id", secretIdFrom(Path.of(file)));
        }
        // Last, so that every other setting wins
        environment.getPropertySources().addLast(new MapPropertySource("healthpackVault", settings));
    }

    private static String secretIdFrom(Path file) {
        try {
            return Files.readString(file).strip();
        } catch (IOException e) {
            throw new FailureAnalyzedException(
                    "The secret ID for Vault can't be read from " + file + ".",
                    "infra/production/vault/setup.sh writes it, and vault.compose.yaml puts it into the container.",
                    e);
        }
    }
}
