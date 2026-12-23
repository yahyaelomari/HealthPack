package com.yahyaelomari.healthpack.document.event;

import com.yahyaelomari.healthpack.document.config.RabbitConfig;
import com.yahyaelomari.healthpack.document.config.RenderProperties;
import com.yahyaelomari.healthpack.document.exception.ImpossibleDocumentException;
import com.yahyaelomari.healthpack.document.service.DocumentJobs;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.support.converter.MessageConversionException;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Decides what happens to a command that failed: it waits for its next try, or it goes to the dead-letter
 * queue. The log names the message only, because a command says which patient sees whom and when.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FailedCommands implements MessageRecoverer {

    static final String FAILURES = "x-failures";

    /** How long RabbitMQ may take to say that it has the message. */
    private static final long PATIENCE_SECONDS = 10;

    private final RabbitTemplate rabbit;
    private final RenderProperties settings;
    private final DocumentJobs jobs;
    private final JsonMapper json;

    @Override
    public void recover(Message message, Throwable failure) {
        Throwable cause = rootOf(failure);
        String problem = cause.getClass().getSimpleName();
        String id = message.getMessageProperties().getMessageId();
        List<Duration> delays = settings.retryDelays();
        int failures = failuresOf(message);
        if (isHopeless(failure) || failures >= delays.size()) {
            note(message, jobs::giveUp);
            log.error("Command {} goes to {}: {}", id, RabbitConfig.DEAD, problem);
            // Without the cause: its text can quote the command, and the container logs what it gets
            throw new AmqpRejectAndDontRequeueException("Command " + id + " could not be carried out");
        }
        Duration delay = delays.get(failures);
        note(message, jobs::tryFailed);
        waitFor(delay, message, failures + 1);
        log.warn("Command {} is tried again in {}: {}", id, delay, problem);
    }

    /** Only for whoever looks at the list of jobs. When the database is down, the command still gets its next try. */
    private void note(Message message, Consumer<String> change) {
        try {
            keyIn(message).ifPresent(change);
        } catch (DataAccessException | TransactionException e) {
            log.warn("A failure was not written down: {}", e.getClass().getSimpleName());
        }
    }

    /** The command leaves its queue only after RabbitMQ has confirmed the copy, so it is never lost in between. */
    private void waitFor(Duration delay, Message message, int failures) {
        message.getMessageProperties().setHeader(FAILURES, failures);
        message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        CorrelationData receipt = new CorrelationData();
        rabbit.send("", RabbitConfig.waitingQueue(delay), message, receipt);
        try {
            boolean taken =
                    receipt.getFuture().get(PATIENCE_SECONDS, TimeUnit.SECONDS).ack();
            if (taken && receipt.getReturned() == null) {
                return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            log.warn("RabbitMQ did not confirm a command: {}", e.getClass().getSimpleName());
        }
        throw new ImmediateRequeueAmqpException("The command stays in " + RabbitConfig.RENDER);
    }

    private static int failuresOf(Message message) {
        return message.getMessageProperties().getHeader(FAILURES) instanceof Number number ? number.intValue() : 0;
    }

    private static boolean isHopeless(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof MessageConversionException || t instanceof ImpossibleDocumentException) {
                return true;
            }
        }
        return false;
    }

    private static Throwable rootOf(Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause;
    }

    /** Empty when the command can't be read, because then there is no job either. */
    private Optional<String> keyIn(Message message) {
        try {
            return json.readTree(message.getBody()).path("idempotencyKey").asStringOpt();
        } catch (JacksonException e) {
            return Optional.empty();
        }
    }
}
