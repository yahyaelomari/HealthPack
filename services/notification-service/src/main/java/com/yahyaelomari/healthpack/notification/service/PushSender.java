package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.config.WebPushProperties;
import com.yahyaelomari.healthpack.notification.domain.Channel;
import com.yahyaelomari.healthpack.notification.domain.NotificationPreference;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.PushSubscription;
import com.yahyaelomari.healthpack.notification.exception.ChannelFailedException;
import com.yahyaelomari.healthpack.notification.exception.NoAddressException;
import com.yahyaelomari.healthpack.notification.grpc.Contact;
import com.yahyaelomari.healthpack.notification.repository.PushSubscriptionRepository;
import com.zerodeplibs.webpush.PushSubscription.Keys;
import com.zerodeplibs.webpush.VAPIDKeyPair;
import com.zerodeplibs.webpush.VAPIDKeyPairs;
import com.zerodeplibs.webpush.header.Urgency.UrgencyOption;
import com.zerodeplibs.webpush.httpclient.StandardHttpClientRequestPreparer;
import com.zerodeplibs.webpush.key.PrivateKeySources;
import com.zerodeplibs.webpush.key.PublicKeySources;
import java.net.http.HttpRequest;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Shows a message in every browser the patient has subscribed. It says as little as possible, because
 * it can appear on a locked phone: what it is about, not with whom or when.
 */
@Service
public class PushSender implements ChannelSender {

    private static final Duration ONE_DAY = Duration.ofDays(1);

    private final PushSubscriptionRepository subscriptions;
    private final MessageSource wording;
    private final OutgoingHttp http;
    private final JsonMapper json;
    private final WebPushProperties settings;
    private final Clock clock;
    private final VAPIDKeyPair keys;

    public PushSender(
            PushSubscriptionRepository subscriptions,
            MessageSource wording,
            OutgoingHttp http,
            JsonMapper json,
            WebPushProperties settings,
            Clock clock) {
        this.subscriptions = subscriptions;
        this.wording = wording;
        this.http = http;
        this.json = json;
        this.settings = settings;
        this.clock = clock;
        // A key that can't be read stops the service here, and not at the first message
        this.keys = settings.isOn()
                ? VAPIDKeyPairs.of(
                        PrivateKeySources.ofPKCS8Bytes(Base64.getDecoder().decode(settings.privateKey())),
                        PublicKeySources.ofUncompressedBytes(
                                Base64.getUrlDecoder().decode(settings.publicKey())))
                : null;
    }

    @Override
    public Channel channel() {
        return Channel.PUSH;
    }

    /** Subscribing a browser is the way to say yes, and unsubscribing it the way to say no. */
    @Override
    public boolean isWanted(NotificationRequest request, NotificationPreference preference) {
        return keys != null && subscriptions.existsByPatientId(request.getRecipientId());
    }

    /** One browser is enough: the others may be switched off for good. */
    @Override
    public void send(NotificationRequest request, Contact contact) {
        List<PushSubscription> browsers = subscriptions.findByPatientIdOrderByCreatedAtDesc(request.getRecipientId());
        byte[] message = write(request);
        int reached = 0;
        ChannelFailedException failure = null;
        for (PushSubscription browser : browsers) {
            try {
                reached += show(message, request, browser) ? 1 : 0;
            } catch (ChannelFailedException e) {
                failure = e;
            }
        }
        if (reached == 0) {
            throw failure != null ? failure : new NoAddressException();
        }
    }

    /** @return false when this browser no longer takes messages; it is then forgotten */
    private boolean show(byte[] message, NotificationRequest request, PushSubscription browser) {
        int status = http.send(toRequest(message, request, browser));
        if (status == 404 || status == 410) {
            subscriptions.delete(browser);
            return false;
        }
        if (status < 200 || status > 299) {
            throw new ChannelFailedException(status);
        }
        return true;
    }

    private HttpRequest.Builder toRequest(byte[] message, NotificationRequest request, PushSubscription browser) {
        Keys browserKeys = new Keys();
        browserKeys.setP256dh(browser.getP256dh());
        browserKeys.setAuth(browser.getAuth());
        com.zerodeplibs.webpush.PushSubscription target = new com.zerodeplibs.webpush.PushSubscription();
        target.setEndpoint(browser.getEndpoint());
        target.setKeys(browserKeys);
        boolean critical = request.getPriority() == Priority.CRITICAL;
        return StandardHttpClientRequestPreparer.getBuilder()
                .pushSubscription(target)
                .vapidJWTExpiresAfter(1, TimeUnit.HOURS)
                .vapidJWTSubject(settings.subject())
                .pushMessage(message)
                .ttl(usefulFor(request).toSeconds(), TimeUnit.SECONDS)
                .urgency(critical ? UrgencyOption.HIGH : UrgencyOption.NORMAL)
                .build(keys)
                .toRequestBuilder();
    }

    /** How long the push service keeps it for a browser that is switched off. */
    private Duration usefulFor(NotificationRequest request) {
        if (request.getExpiresAt() == null) {
            return ONE_DAY;
        }
        Duration left = Duration.between(clock.instant(), request.getExpiresAt());
        return left.compareTo(ONE_DAY) < 0 ? left : ONE_DAY;
    }

    private byte[] write(NotificationRequest request) {
        return json.writeValueAsBytes(Map.of(
                "title", wording.getMessage(request.getTemplate() + ".subject", null, Locale.ENGLISH),
                "body", wording.getMessage("push", null, Locale.ENGLISH),
                "url", request.getTemplate().page()));
    }
}
