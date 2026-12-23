package com.yahyaelomari.healthpack.notification.event;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.notification.config.RabbitConfig;
import com.yahyaelomari.healthpack.notification.exception.AlreadyAcceptedException;
import com.yahyaelomari.healthpack.notification.service.NotificationIntake;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/**
 * Takes send commands off the queue. One that can't be read, or that keeps failing, goes to the
 * dead-letter queue, where it waits for a person instead of blocking the ones behind it.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SendNotificationListener {

    private final NotificationIntake intake;

    @RabbitListener(queues = RabbitConfig.SEND)
    public void onCommand(
            SendNotification command, @Header(name = CorrelationId.HEADER, required = false) String correlationId) {
        try (MDC.MDCCloseable ignored = CorrelationId.open(CorrelationId.acceptOrCreate(correlationId))) {
            intake.accept(command);
        } catch (AlreadyAcceptedException e) {
            log.info("Command {} was already accepted", command.dedupeKey());
        }
    }
}
