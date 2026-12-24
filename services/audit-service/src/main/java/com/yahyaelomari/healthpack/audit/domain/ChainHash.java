package com.yahyaelomari.healthpack.audit.domain;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/**
 * Ties an entry to the one before it. The hash needs a key that is not in the database: with a plain SHA-256,
 * someone who can write to the tables could change an entry and calculate every hash after it again.
 */
public class ChainHash {

    private static final String ALGORITHM = "HmacSHA256";

    private final SecretKey key;

    public ChainHash(String key) {
        this.key = new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }

    /** Takes equally long wherever the difference is, so the time says nothing about the right hash. */
    public static boolean same(String one, String other) {
        return MessageDigest.isEqual(
                one.getBytes(StandardCharsets.US_ASCII), other.getBytes(StandardCharsets.US_ASCII));
    }

    /** @return 64 hexadecimal digits */
    public String next(String previousHash, long position, Instant recordedAt, String event) {
        // Only the event can hold a line break, and it is last. So two different entries never give the same text.
        String entry = previousHash + "\n" + position + "\n" + recordedAt + "\n" + event;
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(entry.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException("Every Java has " + ALGORITHM, e);
        }
    }
}
