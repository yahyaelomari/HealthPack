package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.domain.Channel;
import com.yahyaelomari.healthpack.notification.domain.DeliveryAttempt;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.repository.DeliveryAttemptRepository;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import java.time.Clock;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Saves what became of a message. Short transactions of its own, so none is open while something is sent. */
@Service
@Transactional
@RequiredArgsConstructor
public class DeliveryRecorder {

    private final NotificationRequestRepository requests;
    private final DeliveryAttemptRepository attempts;
    private final Clock clock;

    public void save(NotificationRequest request) {
        requests.save(request);
    }

    public void succeeded(UUID requestId, Channel channel) {
        attempts.save(DeliveryAttempt.succeeded(requestId, channel, clock.instant()));
    }

    public void failed(UUID requestId, Channel channel, String problem) {
        attempts.save(DeliveryAttempt.failed(requestId, channel, problem, clock.instant()));
    }

    /** The channels that have already carried this message, so that a later try leaves them alone. */
    @Transactional(readOnly = true)
    public Set<Channel> channelsThatWorked(UUID requestId) {
        return attempts.findSuccessfulChannels(requestId);
    }
}
