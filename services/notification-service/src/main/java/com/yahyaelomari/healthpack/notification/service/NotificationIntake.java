package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.event.SendNotification;
import com.yahyaelomari.healthpack.notification.exception.AlreadyAcceptedException;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Stores what has to be sent. Sending comes later, so a slow mail server never blocks the queue. */
@Service
@RequiredArgsConstructor
public class NotificationIntake {

    private final NotificationRequestRepository requests;
    private final Clock clock;

    /** @throws AlreadyAcceptedException when two copies of the command arrive at the same moment */
    @Transactional
    public void accept(SendNotification command) {
        if (requests.existsByDedupeKey(command.dedupeKey())) {
            return;
        }
        NotificationRequest request = NotificationRequest.builder()
                .dedupeKey(command.dedupeKey())
                .recipientType(command.recipientType())
                .recipientId(command.recipientId())
                .template(command.template())
                .priority(command.priority())
                .variables(command.variables())
                .acceptedAt(clock.instant())
                .expiresAt(command.expiresAt())
                .correlationId(CorrelationId.current())
                .build();
        try {
            requests.saveAndFlush(request);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("uk_notification_request_dedupe_key")) {
                throw new AlreadyAcceptedException(command.dedupeKey(), e);
            }
            throw e;
        }
    }
}
