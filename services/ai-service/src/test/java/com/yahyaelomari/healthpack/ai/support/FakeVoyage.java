package com.yahyaelomari.healthpack.ai.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Answers in Voyage's place, over real HTTP. Its vectors know nothing about meaning: two texts are close when they share
 * long words. That is enough to test everything around them.
 */
public final class FakeVoyage {

    /** One request as it arrived. */
    public record Request(String path, String authorization, JsonNode body) {

        public List<String> texts() {
            return body.path("input").valueStream().map(JsonNode::asString).toList();
        }
    }

    private static final int DIMENSIONS = 1024;
    private static final int LONG_WORD = 5;

    private final JsonMapper json = JsonMapper.shared();
    private final HttpServer server;
    private final List<Request> requests = new CopyOnWriteArrayList<>();
    private final List<Integer> errors = new CopyOnWriteArrayList<>();

    private volatile Runnable beforeAnswer;
    private volatile String instead;

    public FakeVoyage() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", this::handle);
        server.start();
        reset();
    }

    public String url() {
        return "http://localhost:" + server.getAddress().getPort() + "/v1";
    }

    /** Forgets everything, and works again. */
    public void reset() {
        requests.clear();
        errors.clear();
        beforeAnswer = () -> {};
        instead = null;
    }

    /** The next requests get these errors, one each. After that it works again. */
    public void failsWith(Integer... statuses) {
        errors.addAll(List.of(statuses));
    }

    /** What happens somewhere else while Voyage is thinking. */
    public void whileItThinks(Runnable something) {
        beforeAnswer = something;
    }

    /** From now on every answer is this text, with status 200. */
    public void answersOnly(String text) {
        instead = text;
    }

    public List<Request> requests() {
        return List.copyOf(requests);
    }

    /** Every text that ever left for Voyage since the last reset. */
    public List<String> texts() {
        return requests.stream().flatMap(request -> request.texts().stream()).toList();
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            JsonNode body = json.readTree(exchange.getRequestBody().readAllBytes());
            Request request = new Request(
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("Authorization"),
                    body);
            requests.add(request);
            beforeAnswer.run();
            if (!errors.isEmpty()) {
                // The real one can quote the text in its error
                send(exchange, errors.removeFirst(), "{\"detail\":\"about " + body.path("input") + "\"}");
                return;
            }
            send(exchange, 200, instead != null ? instead : json.writeValueAsString(vectorsFor(request.texts())));
        }
    }

    private static void send(HttpExchange exchange, int status, String text) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }

    private static Map<String, Object> vectorsFor(List<String> texts) {
        List<Map<String, Object>> vectors = new ArrayList<>(IntStream.range(0, texts.size())
                .mapToObj(index -> Map.<String, Object>of("index", index, "embedding", vectorOf(texts.get(index))))
                .toList());
        // Nobody promises that they come in order
        return Map.of("object", "list", "data", vectors.reversed(), "usage", Map.of("total_tokens", 7));
    }

    private static double[] vectorOf(String text) {
        double[] vector = new double[DIMENSIONS];
        // Never all zeros, because such a vector has no direction. It counts for little
        vector[0] = 0.01;
        for (String word : text.toLowerCase(Locale.ROOT).split("[^\\p{L}]+")) {
            if (word.length() >= LONG_WORD) {
                vector[1 + Math.floorMod(word.hashCode(), DIMENSIONS - 1)] = 1;
            }
        }
        return vector;
    }
}
