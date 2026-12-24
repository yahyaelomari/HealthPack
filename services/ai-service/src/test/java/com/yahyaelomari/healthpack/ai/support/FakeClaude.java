package com.yahyaelomari.healthpack.ai.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Answers in Claude's place, over real HTTP and as a stream of events, so that the tests use Anthropic's own library. The
 * events are written like the ones in the documentation of the Messages API.
 */
public final class FakeClaude {

    /** One request as it arrived. */
    public record Request(String path, String key, JsonNode body) {

        /** The content of the last message, which holds the documents and the question. */
        public List<JsonNode> lastMessage() {
            return body.path("messages")
                    .valueStream()
                    .toList()
                    .getLast()
                    .path("content")
                    .valueStream()
                    .toList();
        }

        /** The documents that came with the question, in their order. */
        public List<JsonNode> documents() {
            return lastMessage().stream()
                    .filter(block -> "document".equals(block.path("type").asString()))
                    .toList();
        }
    }

    /** What it does with a request. */
    @FunctionalInterface
    public interface Behaviour {
        void answer(Request request, Events events) throws IOException;
    }

    private final JsonMapper json = JsonMapper.shared();
    private final HttpServer server;
    private final List<Request> requests = new CopyOnWriteArrayList<>();

    private volatile Behaviour behaviour;
    private volatile CountDownLatch hungUp;

    public FakeClaude() {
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
        return "http://localhost:" + server.getAddress().getPort();
    }

    /** Forgets everything, and answers with one sentence that rests on the first document. */
    public void reset() {
        requests.clear();
        hungUp = new CountDownLatch(1);
        behaviour = (_, events) -> {
            events.start();
            events.text("It was normal.", 0, "in the normal range");
            events.end("end_turn");
        };
    }

    public void does(Behaviour next) {
        behaviour = next;
    }

    public List<Request> requests() {
        return List.copyOf(requests);
    }

    /** Whether our side closes the connection within this time, while an answer is still being written. */
    public boolean isHungUpOnWithin(Duration time) throws InterruptedException {
        return hungUp.await(time.toMillis(), TimeUnit.MILLISECONDS);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            Request request = new Request(
                    exchange.getRequestURI().getPath(),
                    exchange.getRequestHeaders().getFirst("X-Api-Key"),
                    json.readTree(exchange.getRequestBody().readAllBytes()));
            requests.add(request);
            behaviour.answer(request, new Events(exchange));
        }
    }

    /** The stream, event by event. */
    public final class Events {

        private final HttpExchange exchange;
        private int block;

        private Events(HttpExchange exchange) {
            this.exchange = exchange;
        }

        /** An error instead of a stream. */
        public void refuse(int status, String type) throws IOException {
            byte[] body = json.writeValueAsBytes(
                    Map.of("type", "error", "error", Map.of("type", type, "message", "about the question")));
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.getResponseHeaders().add("X-Should-Retry", "false"); // the tests don't want to wait
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        }

        public void start() throws IOException {
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            send("message_start", """
                    {"type":"message_start","message":{"id":"msg_1","type":"message","role":"assistant",\
                    "model":"claude-opus-5-6","content":[],"stop_reason":null,"stop_sequence":null,\
                    "usage":{"input_tokens":412,"cache_creation_input_tokens":0,"cache_read_input_tokens":780,\
                    "output_tokens":1}}}""");
        }

        /** What Claude does before it writes. Its text is empty, unless somebody asks for it. */
        public void thinking() throws IOException {
            startBlock("{\"type\":\"thinking\",\"thinking\":\"\",\"signature\":\"\"}");
            delta(Map.of("type", "signature_delta", "signature", "c2lnbmVk"));
            stopBlock();
        }

        /** A block of text without any citation. */
        public void text(String... parts) throws IOException {
            startBlock("{\"type\":\"text\",\"text\":\"\"}");
            for (String part : parts) {
                delta(Map.of("type", "text_delta", "text", part));
            }
            stopBlock();
        }

        /** A block of text that rests on a document. */
        public void text(String text, int document, String quote) throws IOException {
            startBlock("{\"type\":\"text\",\"text\":\"\",\"citations\":[]}");
            delta(Map.of("type", "text_delta", "text", text));
            cite(document, quote);
            stopBlock();
        }

        private void cite(int document, String quote) throws IOException {
            delta(Map.of(
                    "type",
                    "citations_delta",
                    "citation",
                    Map.of(
                            "type",
                            "char_location",
                            "cited_text",
                            quote,
                            "document_index",
                            document,
                            "document_title",
                            String.valueOf(document + 1),
                            "start_char_index",
                            0,
                            "end_char_index",
                            quote.length())));
        }

        public void end(String stopReason) throws IOException {
            send(
                    "message_delta",
                    "{\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"" + stopReason
                            + "\",\"stop_sequence\":null},\"usage\":{\"output_tokens\":57}}");
            send("message_stop", "{\"type\":\"message_stop\"}");
        }

        /** Something went wrong at Claude after the answer had begun. */
        public void error(String type) throws IOException {
            send("error", "{\"type\":\"error\",\"error\":{\"type\":\"" + type + "\",\"message\":\"invented\"}}");
        }

        /** Goes on writing until our side hangs up. */
        public void neverEnds() throws IOException {
            startBlock("{\"type\":\"text\",\"text\":\"\"}");
            try {
                while (true) {
                    delta(Map.of("type", "text_delta", "text", "and "));
                    Thread.sleep(20);
                }
            } catch (IOException e) {
                hungUp.countDown();
                throw e;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        private void startBlock(String content) throws IOException {
            send(
                    "content_block_start",
                    "{\"type\":\"content_block_start\",\"index\":" + block + ",\"content_block\":" + content + "}");
        }

        private void delta(Map<String, Object> delta) throws IOException {
            send(
                    "content_block_delta",
                    json.writeValueAsString(Map.of("type", "content_block_delta", "index", block, "delta", delta)));
        }

        private void stopBlock() throws IOException {
            send("content_block_stop", "{\"type\":\"content_block_stop\",\"index\":" + block + "}");
            block++;
        }

        private void send(String name, String data) throws IOException {
            OutputStream body = exchange.getResponseBody();
            body.write(("event: " + name + "\ndata: " + data + "\n\n").getBytes(StandardCharsets.UTF_8));
            body.flush();
        }
    }
}
