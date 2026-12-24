package com.yahyaelomari.healthpack.common.vault;

import org.springframework.boot.autoconfigure.AutoConfigurationImportFilter;
import org.springframework.boot.autoconfigure.AutoConfigurationMetadata;

/**
 * Leaves out everything that Spring Cloud Vault adds to a running application. Secrets are read before there is a bean, so
 * a service needs no client for Vault later on, and no health check that turns red because Vault is sealed.
 *
 * <p>{@code spring.cloud.vault.enabled=false} would be the usual switch, but it leaves two beans, and a service that
 * should read from Vault would skip it without a word.
 */
class NoVaultBeans implements AutoConfigurationImportFilter {

    private static final String FROM_SPRING_CLOUD_VAULT = "org.springframework.cloud.vault.";

    @Override
    public boolean[] match(String[] autoConfigurations, AutoConfigurationMetadata metadata) {
        boolean[] wanted = new boolean[autoConfigurations.length];
        for (int i = 0; i < wanted.length; i++) {
            // Another filter may have left a gap
            wanted[i] = autoConfigurations[i] == null || !autoConfigurations[i].startsWith(FROM_SPRING_CLOUD_VAULT);
        }
        return wanted;
    }
}
