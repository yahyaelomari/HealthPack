package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.config.DeliveryProperties;
import com.yahyaelomari.healthpack.notification.domain.Channel;
import com.yahyaelomari.healthpack.notification.domain.DeliveryAttempt;
import com.yahyaelomari.healthpack.notification.domain.NotificationPreference;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import com.yahyaelomari.healthpack.notification.grpc.Contact;
import com.yahyaelomari.healthpack.notification.grpc.PatientClient;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Decides what happens to one message that is due: send it, wait, or drop it. There is no transaction
 * here on purpose: it calls patient-service and the mail server, and both can be slow.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Delivery {

    private final NotificationRequestRepository requests;
    private final PreferenceService preferences;
    private final PatientClient patients;
    private final EmailWriter writer;
    private final EmailSender sender;
    private final DeliveryRecorder recorder;
    private final DeliveryProperties settings;
    private final Clock clock;

    public void deliver(UUID requestId) {
        NotificationRequest request = requests.findById(requestId).orElseThrow();
        Instant now = clock.instant();
        if (request.isExpiredAt(now)) {
            request.expire();
        } else if (request.getPriority() == Priority.CRITICAL || isWelcome(request, now)) {
            send(request, now);
            return;
        }
        recorder.save(request);
    }

    /** False when the recipient doesn't want this, or not at this hour. The request then knows what is next. */
    private boolean isWelcome(NotificationRequest request, Instant now) {
        NotificationPreference preference = preferences.of(request.getRecipientId());
        if (!preference.isEmailEnabled()) {
            request.suppress();
            return false;
        }
        Instant earliest = preference.earliestSend(now);
        if (earliest.isAfter(now)) {
            request.postponeTo(earliest);
            return false;
        }
        return true;
    }

    private void send(NotificationRequest request, Instant now) {
        UUID id = request.getId();
        try {
            Optional<Contact> contact = contactOf(request);
            if (contact.isPresent() && contact.get().doNotContact()) {
                request.suppress();
                recorder.save(request);
                return;
            }
            String address = contact.map(Contact::email).orElse(null);
            if (address == null) {
                request.giveUp();
                recorder.save(request, DeliveryAttempt.failed(id, Channel.EMAIL, "NoAddress", now));
                return;
            }
            sender.send(id, address, writer.write(request.getTemplate(), request.getVariables()));
        } catch (RuntimeException e) {
            // Not the exception itself: a mail server's answer quotes the address
            String problem = e.getClass().getSimpleName();
            request.failed(settings.retryDelays(), now);
            log.warn("Notification {} was not sent, now {}: {}", id, request.getStatus(), problem);
            recorder.save(request, DeliveryAttempt.failed(id, Channel.EMAIL, problem, now));
            return;
        }
        request.sent();
        recorder.save(request, DeliveryAttempt.succeeded(id, Channel.EMAIL, now));
    }

    private Optional<Contact> contactOf(NotificationRequest request) {
        // Practitioners get their first messages with the critical lab values (M7)
        return request.getRecipientType() == RecipientType.PATIENT
                ? patients.contactOf(request.getRecipientId())
                : Optional.empty();
    }
}
