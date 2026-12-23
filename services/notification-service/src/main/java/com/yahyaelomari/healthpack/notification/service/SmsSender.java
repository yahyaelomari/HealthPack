package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.config.SmsProperties;
import com.yahyaelomari.healthpack.notification.domain.Channel;
import com.yahyaelomari.healthpack.notification.domain.NotificationPreference;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.exception.ChannelFailedException;
import com.yahyaelomari.healthpack.notification.exception.NoAddressException;
import com.yahyaelomari.healthpack.notification.grpc.Contact;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Sends a text message through Twilio. */
@Service
@RequiredArgsConstructor
public class SmsSender implements ChannelSender {

    private static final Pattern INTERNATIONAL = Pattern.compile("\\+[1-9][0-9]{6,14}");

    private final MessageWriter writer;
    private final OutgoingHttp http;
    private final SmsProperties settings;

    @Override
    public Channel channel() {
        return Channel.SMS;
    }

    @Override
    public boolean isWanted(NotificationRequest request, NotificationPreference preference) {
        return settings.isOn() && (preference.isSmsEnabled() || request.getPriority() == Priority.CRITICAL);
    }

    @Override
    public void send(NotificationRequest request, Contact contact) {
        String form = Map.of(
                        "To", international(contact.phone()),
                        "From", settings.from(),
                        "Body", writer.sms(request.getTemplate(), request.getVariables()))
                .entrySet()
                .stream()
                .map(field -> field.getKey() + "=" + URLEncoder.encode(field.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        String login = settings.accountSid() + ":" + settings.authToken();
        URI messages = settings.url().resolve("/2010-04-01/Accounts/" + settings.accountSid() + "/Messages.json");
        int status = http.send(HttpRequest.newBuilder(messages)
                .header(
                        "Authorization",
                        "Basic " + Base64.getEncoder().encodeToString(login.getBytes(StandardCharsets.UTF_8)))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString(form)));
        if (status == 400) {
            throw new NoAddressException(); // this number can't get messages, or has unsubscribed
        }
        if (status != 201) {
            throw new ChannelFailedException(status);
        }
    }

    /** Without its country code a number could belong to a stranger in another country. */
    private static String international(String phone) {
        String number = phone == null ? "" : phone.replaceAll("[ ()./-]", "");
        if (!INTERNATIONAL.matcher(number).matches()) {
            throw new NoAddressException();
        }
        return number;
    }
}
