package com.yahyaelomari.healthpack.common.vault;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.http.HttpStatus;
import org.springframework.vault.VaultException;
import org.springframework.vault.authentication.VaultLoginException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;

/** Says what to do when a service gets no secrets from Vault, instead of a hundred lines of stack trace. */
class VaultFailureAnalyzer extends AbstractFailureAnalyzer<VaultException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, VaultException cause) {
        // The outer message only says what the login was for
        VaultException login = findCause(cause, VaultLoginException.class);
        String reason = (login == null ? cause : login).getMessage();
        return new FailureAnalysis(
                "This service got no secrets from Vault, so it doesn't start. " + reason.strip(),
                whatToDo(cause, login != null) + " docs/vault.md explains it.",
                cause);
    }

    private String whatToDo(VaultException failure, boolean loginFailed) {
        if (findCause(failure, ResourceAccessException.class) != null) {
            return "Vault doesn't answer: start its container, or correct SPRING_CLOUD_VAULT_URI.";
        }
        HttpStatusCodeException answer = findCause(failure, HttpStatusCodeException.class);
        if (answer != null && answer.getStatusCode() == HttpStatus.SERVICE_UNAVAILABLE) {
            return "Vault is sealed, as after each of its starts: infra/production/vault/setup.sh unseal opens it.";
        }
        if (loginFailed) {
            return "Vault doesn't accept this service's secret ID: infra/production/vault/setup.sh makes a new one.";
        }
        return "A service may only read its own path: compare SPRING_CONFIG_IMPORT with"
                + " infra/production/vault.compose.yaml.";
    }
}
