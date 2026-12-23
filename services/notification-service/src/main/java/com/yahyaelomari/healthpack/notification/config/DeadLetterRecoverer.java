package com.yahyaelomari.healthpack.notification.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.stereotype.Component;

/**
 * Gives up on a command, which moves it to the dead-letter queue. Spring's own version writes the whole
 * command to the log, and that says which patient sees whom and when. This one names the message only.
 */
@Slf4j
@Component
public class DeadLetterRecoverer implements MessageRecoverer {

    @Override
    public void recover(Message message, Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        String id = message.getMessageProperties().getMessageId();
        log.error(
                "Command {} goes to {}: {}",
                id,
                RabbitConfig.DEAD,
                cause.getClass().getSimpleName());
        // Without the cause: its text can quote the command as well, and the container logs what it gets
        throw new AmqpRejectAndDontRequeueException("Command " + id + " could not be carried out");
    }
}
