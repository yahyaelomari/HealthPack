package com.yahyaelomari.healthpack.document.domain;

/**
 * A file in object storage.
 *
 * @param key its name there
 * @param sha256 its fingerprint in hex, to notice when it was changed
 */
public record PdfFile(String key, String sha256, long sizeBytes, int pageCount, boolean signed) {}
