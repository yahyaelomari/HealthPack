package com.yahyaelomari.healthpack.document.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The clinic's key for digital signatures. Documents are not signed until there is one;
 * scripts/signing-key.sh makes one to try it out.
 *
 * @param keystore the path of a PKCS#12 file with one private key and its certificate
 */
@ConfigurationProperties("healthpack.pdf.signing")
public record SigningProperties(String keystore, String password) {

    public boolean isOn() {
        return keystore != null && !keystore.isBlank();
    }

    @Override
    public String toString() {
        return "SigningProperties{on=" + isOn() + "}"; // the password is a secret
    }
}
