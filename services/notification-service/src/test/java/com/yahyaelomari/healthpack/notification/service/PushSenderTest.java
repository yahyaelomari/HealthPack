package com.yahyaelomari.healthpack.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.yahyaelomari.healthpack.notification.config.WebPushProperties;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.PushSubscription;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import com.yahyaelomari.healthpack.notification.exception.ChannelFailedException;
import com.yahyaelomari.healthpack.notification.exception.NoAddressException;
import com.yahyaelomari.healthpack.notification.grpc.Contact;
import com.yahyaelomari.healthpack.notification.repository.PushSubscriptionRepository;
import com.yahyaelomari.healthpack.notification.support.BrowserKeys;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.BeanUtils;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

/** Against a fake push service that speaks HTTP, with a key pair from the script people run. */
class PushSenderTest {

    private static final Instant NOON = Instant.parse("2099-01-05T12:00:00Z");
    private static final UUID PATIENT = UUID.randomUUID();
    private static final Contact NOBODY = new Contact(null, null, false);

    private static Map<String, String> keys;

    private final PushSubscriptionRepository subscriptions = mock(PushSubscriptionRepository.class);
    private final Queue<Received> received = new ConcurrentLinkedQueue<>();
    private HttpServer pushService;
    private PushSender sender;

    private record Received(String path, Map<String, String> headers, byte[] body) {}

    @BeforeAll
    static void makeKeys() throws IOException, InterruptedException {
        Process script = new ProcessBuilder(
                        Path.of("../../scripts/vapid-keys.sh").toAbsolutePath().toString())
                .start();
        String lines = new String(script.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(script.waitFor()).isZero();
        keys = lines.lines().collect(Collectors.toMap(line -> line.split("=", 2)[0], line -> line.split("=", 2)[1]));
    }

    @BeforeEach
    void startPushService() throws IOException {
        // A path such as /410 is answered with that status
        pushService = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        pushService.createContext("/", this::answer);
        pushService.start();
        ResourceBundleMessageSource wording = new ResourceBundleMessageSource();
        wording.setBasename("email");
        sender = new PushSender(
                subscriptions,
                wording,
                new OutgoingHttp(),
                JsonMapper.shared(),
                new WebPushProperties(
                        keys.get("VAPID_PUBLIC_KEY"),
                        keys.get("VAPID_PRIVATE_KEY"),
                        "mailto:admin@healthpack.test",
                        List.of("fcm.googleapis.com")),
                Clock.fixed(NOON, ZoneOffset.UTC));
    }

    @AfterEach
    void stopPushService() {
        pushService.stop(0);
    }

    @Test
    void theMessageIsEncryptedSignedAndKeptOnlyWhileItIsUseful() {
        subscribed(201);

        sender.send(request(Priority.ROUTINE, NOON.plusSeconds(600)), NOBODY);

        Received message = received.element();
        assertThat(message.headers())
                .containsEntry("content-encoding", "aes128gcm")
                .containsEntry("ttl", "600")
                .containsEntry("urgency", "normal");
        assertThat(message.headers().get("authorization"))
                .startsWith("vapid t=")
                .contains("k=" + keys.get("VAPID_PUBLIC_KEY"));
        assertThat(new String(message.body(), StandardCharsets.ISO_8859_1)).doesNotContain("appointment", "Doe");
    }

    @Test
    void aCriticalMessageIsUrgentAndOneWithoutAnEndIsKeptForADay() {
        subscribed(201);

        sender.send(request(Priority.CRITICAL, null), NOBODY);

        assertThat(received.element().headers())
                .containsEntry("urgency", "high")
                .containsEntry("ttl", "86400");
    }

    @ParameterizedTest
    @ValueSource(ints = {404, 410})
    void aBrowserThatNoLongerTakesMessagesIsForgotten(int status) {
        PushSubscription gone = subscribed(status).getFirst();

        NotificationRequest request = request(Priority.ROUTINE, null);
        assertThatThrownBy(() -> sender.send(request, NOBODY)).isInstanceOf(NoAddressException.class);

        verify(subscriptions).delete(gone);
    }

    @ParameterizedTest
    @ValueSource(ints = {302, 429, 500})
    void aPushServiceThatRefusesIsAskedAgainLater(int status) {
        subscribed(status);

        NotificationRequest request = request(Priority.ROUTINE, null);
        assertThatThrownBy(() -> sender.send(request, NOBODY)).isInstanceOf(ChannelFailedException.class);

        verify(subscriptions, never()).delete(any());
        assertThat(received).hasSize(1); // a redirect is not followed
    }

    @Test
    void oneBrowserThatWorksIsEnough() {
        subscribed(500, 201, 410);

        sender.send(request(Priority.ROUTINE, null), NOBODY);

        assertThat(received).hasSize(3);
    }

    @Test
    void aPushServiceThatIsDownIsAskedAgainLater() {
        subscribed(201);
        pushService.stop(0);

        NotificationRequest request = request(Priority.ROUTINE, null);
        assertThatThrownBy(() -> sender.send(request, NOBODY)).isInstanceOf(ChannelFailedException.class);
    }

    @Test
    void itIsWantedByWhoeverHasSubscribedABrowserUnlessThereIsNoKey() {
        when(subscriptions.existsByPatientId(PATIENT)).thenReturn(true);
        NotificationRequest request = request(Priority.ROUTINE, null);
        WebPushProperties noKey = new WebPushProperties("", "", "mailto:a@b.test", List.of("fcm.googleapis.com"));
        PushSender off = new PushSender(subscriptions, null, null, null, noKey, Clock.systemUTC());

        assertThat(sender.isWanted(request, null)).isTrue();
        assertThat(off.isWanted(request, null)).isFalse();
    }

    private void answer(HttpExchange exchange) throws IOException {
        Map<String, String> headers = exchange.getRequestHeaders().entrySet().stream()
                .collect(Collectors.toMap(
                        header -> header.getKey().toLowerCase(Locale.ROOT),
                        header -> header.getValue().getFirst()));
        String path = exchange.getRequestURI().getPath();
        received.add(new Received(path, headers, exchange.getRequestBody().readAllBytes()));
        exchange.getResponseHeaders().add("Location", "/201");
        exchange.sendResponseHeaders(Integer.parseInt(path.substring(1)), -1);
        exchange.close();
    }

    /** One browser per status, which is what the push service will answer for it. */
    private List<PushSubscription> subscribed(int... answers) {
        List<PushSubscription> browsers = Arrays.stream(answers)
                .mapToObj(status -> {
                    PushSubscription browser = BeanUtils.instantiateClass(PushSubscription.class);
                    ReflectionTestUtils.setField(browser, "id", UUID.randomUUID());
                    ReflectionTestUtils.setField(
                            browser,
                            "endpoint",
                            "http://localhost:" + pushService.getAddress().getPort() + "/" + status);
                    BrowserKeys own = BrowserKeys.random();
                    ReflectionTestUtils.setField(browser, "p256dh", own.p256dh());
                    ReflectionTestUtils.setField(browser, "auth", own.auth());
                    return browser;
                })
                .toList();
        when(subscriptions.findByPatientIdOrderByCreatedAtDesc(PATIENT)).thenReturn(browsers);
        return browsers;
    }

    private static NotificationRequest request(Priority priority, Instant expiresAt) {
        return NotificationRequest.builder()
                .dedupeKey("appointment-booked:1")
                .recipientType(RecipientType.PATIENT)
                .recipientId(PATIENT)
                .template(NotificationTemplate.APPOINTMENT_BOOKED)
                .priority(priority)
                .variables(Map.of("practitioner", "Dr. Jamie Doe"))
                .acceptedAt(NOON)
                .expiresAt(expiresAt)
                .build();
    }
}
