package com.yahyaelomari.healthpack.document.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import com.yahyaelomari.healthpack.document.storage.DocumentStore;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.s3.S3Client;

/** What goes over the wire. MinIO, which the other tests use, also takes what other storages refuse. */
class StorageConfigTest {

    private static final byte[] PDF = "%PDF-1.7 invented".getBytes(StandardCharsets.UTF_8);
    /** Not the real one. A storage would refuse it, but this server only listens. */
    private static final String FINGERPRINT = "00".repeat(32);

    /** Cloudflare R2 answers 403 to a file that comes in signed pieces, which is what Amazon's library does by itself. */
    @Test
    void aFileIsSentInOnePiece() throws IOException {
        AtomicReference<byte[]> body = new AtomicReference<>();
        AtomicReference<String> signedContent = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            body.set(exchange.getRequestBody().readAllBytes());
            signedContent.set(exchange.getRequestHeaders().getFirst("x-amz-content-sha256"));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        StorageProperties storage =
                storageAt(URI.create("http://localhost:" + server.getAddress().getPort()));
        try (S3Client s3 = new StorageConfig().s3Client(storage)) {
            new DocumentStore(s3, storage).put("a/document.pdf", PDF, FINGERPRINT);
        } finally {
            server.stop(0);
        }

        assertThat(body.get()).isEqualTo(PDF);
        assertThat(signedContent.get()).doesNotStartWith("STREAMING");
    }

    private static StorageProperties storageAt(URI address) {
        return new StorageProperties(
                address, address, "auto", "documents", "invented", "invented", true, Duration.ofMinutes(5));
    }
}
