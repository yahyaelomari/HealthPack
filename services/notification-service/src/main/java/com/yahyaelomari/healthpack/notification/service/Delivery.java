package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.config.DeliveryProperties;
import com.yahyaelomari.healthpack.notification.domain.Channel;
import com.yahyaelomari.healthpack.notification.domain.NotificationPreference;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.exception.ContactUnavailableException;
import com.yahyaelomari.healthpack.notification.exception.NoAddressException;
import com.yahyaelomari.healthpack.notification.grpc.Contact;
import com.yahyaelomari.healthpack.notification.grpc.PatientClient;
import com.yahyaelomari.healthpack.notification.grpc.PractitionerClient;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Decides what happens to one message that is due: send it, wait, or drop it. There is no transaction
 * here on purpose: it calls other services, the mail server and more, and all of them can be slow.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Delivery {

    /** Somebody without a record. */
    private static final Contact UNKNOWN = new Contact(null, null, false);

    private final NotificationRequestRepository requests;
    private final PreferenceService preferences;
    private final PatientClient patients;
    private final PractitionerClient practitioners;
    private final List<ChannelSender> senders;
    private final DeliveryRecorder recorder;
    private final DeliveryProperties settings;
    private final Clock clock;

    public void deliver(UUID requestId) {
        NotificationRequest request = requests.findById(requestId).orElseThrow();
        decide(request, clock.instant());
        recorder.save(request);
    }

    private void decide(NotificationRequest request, Instant now) {
        if (request.isExpiredAt(now)) {
            request.expire();
            return;
        }
        NotificationPreference preference = preferences.of(request.getRecipientId());
        Instant earliest = request.getPriority() == Priority.CRITICAL ? now : preference.earliestSend(now);
        if (earliest.isAfter(now)) {
            request.postponeTo(earliest);
            return;
        }
        List<ChannelSender> wanted = senders.stream()
                .filter(sender -> sender.isWanted(request, preference))
                .toList();
        if (wanted.isEmpty()) {
            request.suppress();
            return;
        }
        Contact contact;
        try {
            contact = contactOf(request);
        } catch (ContactUnavailableException e) {
            log.warn("Notification {} has to wait: {}", request.getId(), e.getMessage());
            tryAgainOrGiveUp(request, now);
            return;
        }
        if (contact.doNotContact()) {
            request.suppress();
            return;
        }
        send(request, contact, wanted, now);
    }

    private void send(NotificationRequest request, Contact contact, List<ChannelSender> wanted, Instant now) {
        UUID id = request.getId();
        Set<Channel> worked = EnumSet.noneOf(Channel.class);
        worked.addAll(recorder.channelsThatWorked(id));
        boolean mayWorkLater = false;
        for (ChannelSender sender : wanted) {
            Channel channel = sender.channel();
            if (worked.contains(channel)) {
                continue; // an earlier try got this far, and only another channel failed
            }
            try {
                sender.send(request, contact);
                recorder.succeeded(id, channel);
                worked.add(channel);
            } catch (NoAddressException e) {
                recorder.failed(id, channel, "NoAddress");
            } catch (RuntimeException e) {
                // Not the exception itself: a mail server's answer quotes the address
                String problem = e.getClass().getSimpleName();
                log.warn("Notification {} was not sent by {}: {}", id, channel, problem);
                recorder.failed(id, channel, problem);
                mayWorkLater = true;
            }
        }
        if (mayWorkLater && request.hasTriesLeft(settings.retryDelays())) {
            request.tryAgain(settings.retryDelays(), now);
        } else if (worked.isEmpty()) {
            giveUp(request);
        } else {
            request.sent();
        }
    }

    private void tryAgainOrGiveUp(NotificationRequest request, Instant now) {
        if (request.hasTriesLeft(settings.retryDelays())) {
            request.tryAgain(settings.retryDelays(), now);
        } else {
            giveUp(request);
        }
    }

    private static void giveUp(NotificationRequest request) {
        request.giveUp();
        if (request.getPriority() == Priority.CRITICAL) {
            log.error("Critical notification {} reached nobody", request.getId());
        }
    }

    private Contact contactOf(NotificationRequest request) {
        UUID id = request.getRecipientId();
        Optional<Contact> contact =
                switch (request.getRecipientType()) {
                    case PATIENT -> patients.contactOf(id);
                    case PRACTITIONER -> practitioners.contactOf(id);
                };
        return contact.orElse(UNKNOWN);
    }
}
