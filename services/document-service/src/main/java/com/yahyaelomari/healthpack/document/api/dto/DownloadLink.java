package com.yahyaelomari.healthpack.document.api.dto;

import java.net.URI;
import java.time.Instant;

/** Anyone who has the address can open the file until then, so don't store it or pass it on. */
public record DownloadLink(URI url, Instant expiresAt) {

    @Override
    public String toString() {
        return "DownloadLink{expiresAt=" + expiresAt + "}"; // the address opens the file
    }
}
