package com.yahyaelomari.healthpack.chat.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import jakarta.websocket.ContainerProvider;
import jakarta.websocket.WebSocketContainer;
import java.lang.reflect.Type;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.WebSocketClient;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What the web app does over a live connection: the same frames, over a real WebSocket. */
public final class LiveClient implements AutoCloseable {

    public static final String WEB_APP = "http://localhost:3030";

    private static final int LARGE = 64 * 1024;
    private static final Duration SOON = Duration.ofSeconds(10);
    private static final ThreadPoolTaskScheduler SCHEDULER = scheduler();
    private static final JsonMapper JSON = new JsonMapper();

    private final CompletableFuture<CloseStatus> closed = new CompletableFuture<>();
    private final StompSession session;
    private final Frames errors;

    private LiveClient(int port, String ticket, StompHeaders connect) throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(noticingTheEnd());
        client.setTaskScheduler(SCHEDULER);
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.setOrigin(WEB_APP);
        session = client.connectAsync(address(port, ticket), handshake, connect, new StompSessionHandlerAdapter() {})
                .get(SOON.toSeconds(), TimeUnit.SECONDS);
        session.setAutoReceipt(true);
        errors = subscribe("/user/queue/errors");
    }

    public static LiveClient connect(int port, String ticket) throws Exception {
        return connect(port, ticket, new StompHeaders());
    }

    public static LiveClient connect(int port, String ticket, StompHeaders headers) throws Exception {
        return new LiveClient(port, ticket, headers);
    }

    public static URI address(int port, String ticket) {
        return URI.create("ws://localhost:" + port + "/ws/chat" + (ticket == null ? "" : "?ticket=" + ticket));
    }

    /** Waits until RabbitMQ has it, so nothing sent after this is missed. */
    public Frames subscribe(String destination) {
        StompHeaders headers = new StompHeaders();
        headers.setDestination(destination);
        return subscribe(headers);
    }

    public Frames subscribe(StompHeaders headers) {
        CompletableFuture<Void> active = new CompletableFuture<>();
        Frames frames = new Frames();
        session.subscribe(headers, frames).addReceiptTask(() -> active.complete(null));
        await().atMost(SOON).until(active::isDone);
        return frames;
    }

    /** For a subscription that is refused, and so never becomes active. */
    public Frames trySubscribe(String destination) {
        Frames frames = new Frames();
        session.subscribe(destination, frames);
        return frames;
    }

    public void send(String destination, String json) {
        session.send(destination, json.getBytes(StandardCharsets.UTF_8));
    }

    public StompSession session() {
        return session;
    }

    /** What came to /user/queue/errors. */
    public Frames errors() {
        return errors;
    }

    /** Waits for the server to end the connection. */
    public CloseStatus end() throws Exception {
        return closed.get(20, TimeUnit.SECONDS);
    }

    @Override
    public void close() {
        if (session.isConnected()) {
            session.disconnect();
        }
    }

    private WebSocketClient noticingTheEnd() {
        WebSocketContainer container = ContainerProvider.getWebSocketContainer();
        container.setDefaultMaxTextMessageBufferSize(LARGE);
        WebSocketClient client = new StandardWebSocketClient(container);
        return new WebSocketClient() {
            @Override
            public CompletableFuture<WebSocketSession> execute(
                    WebSocketHandler handler, String address, Object... variables) {
                return client.execute(new NoticesTheEnd(handler), address, variables);
            }

            @Override
            public CompletableFuture<WebSocketSession> execute(
                    WebSocketHandler handler, WebSocketHttpHeaders headers, URI address) {
                return client.execute(new NoticesTheEnd(handler), headers, address);
            }
        };
    }

    private final class NoticesTheEnd extends WebSocketHandlerDecorator {

        private NoticesTheEnd(WebSocketHandler handler) {
            super(handler);
        }

        @Override
        public void afterConnectionClosed(WebSocketSession socket, CloseStatus status) throws Exception {
            closed.complete(status);
            super.afterConnectionClosed(socket, status);
        }
    }

    private static ThreadPoolTaskScheduler scheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setDaemon(true);
        scheduler.initialize();
        return scheduler;
    }

    /** What one subscription got, in the order it came. */
    public static final class Frames implements StompFrameHandler {

        private final BlockingQueue<JsonNode> received = new LinkedBlockingQueue<>();

        @Override
        public Type getPayloadType(StompHeaders headers) {
            return byte[].class;
        }

        @Override
        public void handleFrame(StompHeaders headers, Object payload) {
            received.add(JSON.readTree((byte[]) payload));
        }

        public JsonNode next() throws InterruptedException {
            JsonNode frame = received.poll(SOON.toSeconds(), TimeUnit.SECONDS);
            assertThat(frame).as("a frame within " + SOON).isNotNull();
            return frame;
        }

        /** Skips the others, for example who came and left. */
        public JsonNode next(String kind) throws InterruptedException {
            JsonNode frame = next();
            while (!kind.equals(frame.path("kind").asString())) {
                frame = next();
            }
            return frame;
        }

        /** Nothing may be on its way any more when this is asked. */
        public boolean isEmpty() {
            return received.isEmpty();
        }
    }
}
