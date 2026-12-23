package com.yahyaelomari.healthpack.notification.service;

import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Sends what is due, in one copy of the service at a time so that nobody gets an email twice. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeliveryJob {

    private static final Limit BATCH = Limit.of(100);

    /**
     * A critical message that arrives during a run is the first of the next one, so a run is short. One message takes 20
     * seconds at worst, so even the last of a run ends long before the lock's five minutes.
     */
    private static final Duration LONGEST_RUN = Duration.ofSeconds(20);

    private final NotificationRequestRepository requests;
    private final Delivery delivery;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${healthpack.notification.delivery.interval}")
    @SchedulerLock(name = "delivery", lockAtMostFor = "5m")
    public void sendDue() {
        long end = System.nanoTime() + LONGEST_RUN.toNanos();
        for (UUID id : requests.findDue(clock.instant(), BATCH)) {
            if (System.nanoTime() - end > 0) {
                return; // the rest is for the next run
            }
            try {
                delivery.deliver(id);
            } catch (RuntimeException e) {
                // One message must not keep the others waiting
                log.error(
                        "Notification {} could not be handled: {}",
                        id,
                        e.getClass().getSimpleName());
            }
        }
    }
}
