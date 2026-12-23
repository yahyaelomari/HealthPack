package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.notification.api.dto.PushKeyResponse;
import com.yahyaelomari.healthpack.notification.api.dto.PushSubscriptionResponse;
import com.yahyaelomari.healthpack.notification.api.dto.SubscribeRequest;
import com.yahyaelomari.healthpack.notification.config.WebPushProperties;
import com.yahyaelomari.healthpack.notification.domain.PushSubscription;
import com.yahyaelomari.healthpack.notification.exception.PushIsOffException;
import com.yahyaelomari.healthpack.notification.exception.PushSubscriptionNotFoundException;
import com.yahyaelomari.healthpack.notification.exception.UnknownPushServiceException;
import com.yahyaelomari.healthpack.notification.repository.PushSubscriptionRepository;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
@RequiredArgsConstructor
public class PushSubscriptionService {

    /** More than anybody uses. Each message goes to all of them, so there has to be an end. */
    static final int MOST_BROWSERS = 10;

    private final PushSubscriptionRepository subscriptions;
    private final PatientAccess patientAccess;
    private final WebPushProperties settings;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PushKeyResponse key() {
        requireOn();
        return new PushKeyResponse(settings.publicKey());
    }

    public PushSubscriptionResponse subscribe(SubscribeRequest request) {
        requireOn();
        if (!settings.isPushService(request.endpoint())) {
            throw new UnknownPushServiceException();
        }
        subscriptions.put(
                UUID.randomUUID(),
                request.patientId(),
                request.endpoint(),
                request.keys().p256dh(),
                request.keys().auth(),
                clock.instant());
        List<PushSubscription> all = subscriptions.findByPatientIdOrderByCreatedAtDesc(request.patientId());
        if (all.size() > MOST_BROWSERS) {
            subscriptions.deleteAll(all.subList(MOST_BROWSERS, all.size()));
        }
        return new PushSubscriptionResponse(
                subscriptions.findByEndpoint(request.endpoint()).orElseThrow().getId());
    }

    /** Someone else's subscription is "not found", so that nobody can find out which IDs exist. */
    public void unsubscribe(UUID id) {
        PushSubscription subscription = subscriptions
                .findById(id)
                .filter(found -> patientAccess.allows(found.getPatientId()))
                .orElseThrow(() -> new PushSubscriptionNotFoundException(id));
        subscriptions.delete(subscription);
    }

    private void requireOn() {
        if (!settings.isOn()) {
            throw new PushIsOffException();
        }
    }
}
