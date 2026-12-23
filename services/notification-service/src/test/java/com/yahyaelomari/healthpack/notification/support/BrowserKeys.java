package com.yahyaelomari.healthpack.notification.support;

import java.security.GeneralSecurityException;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;
import java.util.Base64;

/** What a browser makes when somebody subscribes: a public key and a shared secret, new every time. */
public record BrowserKeys(String p256dh, String auth) {

    public static BrowserKeys random() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            byte[] encoded = ((ECPublicKey) generator.generateKeyPair().getPublic()).getEncoded();
            byte[] secret = new byte[16];
            new SecureRandom().nextBytes(secret);
            // The point itself is the last 65 bytes of the encoded key
            byte[] point = Arrays.copyOfRange(encoded, encoded.length - 65, encoded.length);
            Base64.Encoder base64 = Base64.getUrlEncoder().withoutPadding();
            return new BrowserKeys(base64.encodeToString(point), base64.encodeToString(secret));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
