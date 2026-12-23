package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.domain.DeliveryAttempt;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.repository.DeliveryAttemptRepository;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Saves what became of a message. Short transactions of its own, so none is open while an email is sent. */
@Service
@Transactional
@RequiredArgsConstructor
public class DeliveryRecorder {

    private final NotificationRequestRepository requests;
    private final DeliveryAttemptRepository attempts;

    public void save(NotificationRequest request) {
        requests.save(request);
    }

    public void save(NotificationRequest request, DeliveryAttempt attempt) {
        requests.save(request);
        attempts.save(attempt);
    }
}
