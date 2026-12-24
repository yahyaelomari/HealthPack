package com.yahyaelomari.healthpack.billing.service;

import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Goes on with every payment that stopped halfway, whatever the reason: a crash, a Stripe that didn't answer, an event
 * that never came, a patient who closed the page, or money that has to go back.
 */
@Component
@RequiredArgsConstructor
public class PaymentCheck {

    private static final int BATCH = 50;

    /** Well under the lock's five minutes. What is left is for the next run. */
    private static final Duration LONGEST_RUN = Duration.ofMinutes(1);

    private final PaymentSteps steps;
    private final PaymentSaga saga;

    /**
     * At a fixed rate, because such a job gets a thread of its own. A Stripe that doesn't answer would otherwise hold up
     * the messages for RabbitMQ too.
     */
    @Scheduled(
            initialDelayString = "${healthpack.billing.payment-check-interval}",
            fixedRateString = "${healthpack.billing.payment-check-interval}")
    @SchedulerLock(name = "payment-check", lockAtMostFor = "5m")
    public void goOnWithAll() {
        long end = System.nanoTime() + LONGEST_RUN.toNanos();
        for (UUID payment : steps.due(BATCH)) {
            if (System.nanoTime() > end) {
                return;
            }
            saga.goOn(payment);
        }
    }
}
