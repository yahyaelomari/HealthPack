package com.yahyaelomari.healthpack.common.vault;

import java.util.List;
import java.util.stream.Stream;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.diagnostics.FailureAnalyzedException;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Stops the start when a secret didn't come out of Vault. Spring Cloud Vault only writes a line in the log when a path is
 * empty, and {@code ${AUDIT_KEY:...}} in application.properties would then quietly become the key for development.
 */
class VaultSecretsCheck implements EnvironmentPostProcessor, Ordered {

    /** The names of the secrets that this service needs, with commas between them. */
    static final String NAMES = "healthpack.vault.secrets";

    /** Just after Spring Boot followed {@code spring.config.import}. */
    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER + 1;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String[] names = environment.getProperty(NAMES, String[].class, new String[0]);
        if (names.length == 0
                && environment.getProperty("spring.config.import", "").contains("vault:")) {
            throw new FailureAnalyzedException(
                    "This service reads from Vault, but nothing says which secrets it must find there.",
                    "Name them in HEALTHPACK_VAULT_SECRETS, as infra/production/vault.compose.yaml does.");
        }
        List<String> missing = Stream.of(names)
                .filter(name -> !environment.containsProperty(name))
                .toList();
        if (!missing.isEmpty()) {
            throw new FailureAnalyzedException(
                    "Vault has no " + String.join(", ", missing) + " for this service.",
                    "infra/production/vault/setup.sh writes what is missing. docs/vault.md explains it.");
        }
    }
}
