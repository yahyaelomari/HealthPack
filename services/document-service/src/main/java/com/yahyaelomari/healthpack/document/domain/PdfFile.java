package com.yahyaelomari.healthpack.document.domain;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * A file in object storage.
 *
 * @param key its name there
 * @param sha256 its fingerprint in hex, to notice when it was changed
 */
public record PdfFile(String key, String sha256, long sizeBytes, int pageCount, boolean signed) {

    public static String fingerprintOf(byte[] pdf) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e); // every Java has it
        }
    }
}
