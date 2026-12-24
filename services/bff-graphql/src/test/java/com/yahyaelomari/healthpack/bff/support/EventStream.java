package com.yahyaelomari.healthpack.bff.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** An open page: what arrives, byte for byte and as soon as it arrives. */
public final class EventStream implements AutoCloseable {

    public static final String COMMENT = ":\n\n";
    public static final String COMPLETE = "event:complete\ndata:\n\n";
    /** The connection is closed. */
    public static final String END = "";

    private static final int PATIENCE_SECONDS = 15;

    private final HttpResponse<InputStream> response;
    private final BlockingQueue<String> events = new LinkedBlockingQueue<>();

    private EventStream(HttpResponse<InputStream> response) {
        this.response = response;
        Thread.ofVirtual().start(this::read);
    }

    /** Comes back as soon as the headers are there. */
    public static EventStream open(HttpClient http, HttpRequest request) {
        try {
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                throw new AssertionError("The status is " + response.statusCode() + " and not 200");
            }
            return new EventStream(response);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    public static String next(String part) {
        return "event:next\ndata:{\"data\":{\"recordChanged\":\"" + part + "\"}}\n\n";
    }

    public HttpResponse<InputStream> response() {
        return response;
    }

    /** With the empty line behind it, comments included. */
    public String nextRaw() {
        try {
            String event = events.poll(PATIENCE_SECONDS, TimeUnit.SECONDS);
            if (event == null) {
                throw new AssertionError("Nothing arrived for " + PATIENCE_SECONDS + " seconds");
            }
            return event;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** The next one that isn't a comment. */
    public String next() {
        String event = nextRaw();
        while (event.equals(COMMENT)) {
            event = nextRaw();
        }
        return event;
    }

    public List<String> next(int count) {
        List<String> found = new ArrayList<>();
        while (found.size() < count) {
            found.add(next());
        }
        return found;
    }

    /** Everything but comments that came during this time. */
    public List<String> during(long millis) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis);
        List<String> found = new ArrayList<>();
        String event = events.poll(millis, TimeUnit.MILLISECONDS);
        while (event != null) {
            found.add(event);
            event = events.poll(end - System.nanoTime(), TimeUnit.NANOSECONDS);
        }
        found.removeIf(COMMENT::equals);
        return found;
    }

    /** As when somebody closes the page. */
    @Override
    public void close() {
        try {
            response.body().close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void read() {
        StringBuilder event = new StringBuilder();
        try (InputStream body = response.body()) {
            for (int next = body.read(); next != -1; next = body.read()) {
                event.append(new String(new byte[] {(byte) next}, StandardCharsets.US_ASCII));
                if (event.length() > 1 && event.substring(event.length() - 2).equals("\n\n")) {
                    events.add(event.toString());
                    event.setLength(0);
                }
            }
        } catch (IOException _) {
            // closed by the test, or broken off by the server
        }
        events.add(event.toString());
    }
}
