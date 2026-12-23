package com.yahyaelomari.healthpack.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.yahyaelomari.healthpack.notification.config.SmsProperties;
import com.yahyaelomari.healthpack.notification.domain.NotificationPreference;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import com.yahyaelomari.healthpack.notification.exception.ChannelFailedException;
import com.yahyaelomari.healthpack.notification.exception.NoAddressException;
import com.yahyaelomari.healthpack.notification.grpc.Contact;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Against a fake Twilio that speaks HTTP. */
class SmsSenderTest {

    private final MessageWriter writer = mock(MessageWriter.class);
    private HttpServer twilio;
    private SmsSender sender;
    private int answer = 201;
    private String path;
    private String login;
    private String form;

    @BeforeEach
    void startTwilio() throws IOException {
        twilio = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        twilio.createContext("/", this::receive);
        twilio.start();
        when(writer.sms(any(), any())).thenReturn("HealthPack: 5 & 6");
        sender = new SmsSender(writer, new OutgoingHttp(), settings("test-account"));
    }

    @AfterEach
    void stopTwilio() {
        twilio.stop(0);
    }

    @Test
    void theMessageReachesTwilioWithOurLogin() {
        sender.send(request(Priority.ROUTINE), phone("+33 (6) 12-34.56 78"));

        assertThat(path).isEqualTo("/2010-04-01/Accounts/test-account/Messages.json");
        assertThat(new String(Base64.getDecoder().decode(login.substring("Basic ".length())), StandardCharsets.UTF_8))
                .isEqualTo("test-account:test-token");
        assertThat(form.split("&"))
                .containsExactlyInAnyOrder("To=%2B33612345678", "From=HealthPack", "Body=HealthPack%3A+5+%26+6");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"06 12 34 56 78", "0033612345678", "+0612345678", "+331"})
    void aNumberWithoutItsCountryCouldBeAStrangers(String number) {
        NotificationRequest request = request(Priority.ROUTINE);
        Contact contact = phone(number);

        assertThatThrownBy(() -> sender.send(request, contact)).isInstanceOf(NoAddressException.class);
        assertThat(form).isNull();
    }

    @Test
    void aNumberThatTwilioRefusesIsNotTriedAgain() {
        answer = 400;
        NotificationRequest request = request(Priority.ROUTINE);
        Contact contact = phone("+33612345678");

        assertThatThrownBy(() -> sender.send(request, contact)).isInstanceOf(NoAddressException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 429, 503})
    void anyOtherRefusalIsTriedAgainLater(int status) {
        answer = status;
        NotificationRequest request = request(Priority.ROUTINE);
        Contact contact = phone("+33612345678");

        assertThatThrownBy(() -> sender.send(request, contact)).isInstanceOf(ChannelFailedException.class);
    }

    @ParameterizedTest(name = "asked for it: {0}, {1}, account: {2} -> {3}")
    @CsvSource({
        "true,  ROUTINE,  test-account, true",
        "false, ROUTINE,  test-account, false",
        "false, CRITICAL, test-account, true",
        "true,  CRITICAL, '',           false",
    })
    void onlyWhoAskedForItGetsOneUnlessItIsCritical(boolean asked, Priority priority, String account, boolean wanted) {
        NotificationPreference preference =
                new NotificationPreference(UUID.randomUUID(), true, asked, null, null, ZoneOffset.UTC);
        SmsSender configured = new SmsSender(writer, new OutgoingHttp(), settings(account));

        assertThat(configured.isWanted(request(priority), preference)).isEqualTo(wanted);
    }

    private void receive(HttpExchange exchange) throws IOException {
        path = exchange.getRequestURI().getPath();
        login = exchange.getRequestHeaders().getFirst("Authorization");
        form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(answer, -1);
        exchange.close();
    }

    private SmsProperties settings(String account) {
        URI url = URI.create("http://localhost:" + twilio.getAddress().getPort());
        return new SmsProperties(url, account, "test-token", "HealthPack");
    }

    private static Contact phone(String number) {
        return new Contact(null, number, false);
    }

    private static NotificationRequest request(Priority priority) {
        return NotificationRequest.builder()
                .dedupeKey("appointment-booked:1")
                .recipientType(RecipientType.PATIENT)
                .recipientId(UUID.randomUUID())
                .template(NotificationTemplate.APPOINTMENT_BOOKED)
                .priority(priority)
                .acceptedAt(Instant.EPOCH)
                .build();
    }
}
