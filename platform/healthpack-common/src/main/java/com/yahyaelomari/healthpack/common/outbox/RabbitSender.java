package com.yahyaelomari.healthpack.common.outbox;

import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.ApplicationContext;

/** Sends messages to RabbitMQ and says which ones it has really taken. */
@Slf4j
class RabbitSender {

    /** How long to wait for the confirmations of one batch. */
    private static final Duration PATIENCE = Duration.ofSeconds(10);

    private final RabbitTemplate rabbit;

    /** @param context where the template finds the registry for traces. Without it, it sends without one and says nothing */
    RabbitSender(CachingConnectionFactory connections, ApplicationContext context) {
        if (!connections.isPublisherConfirms() || !connections.isPublisherReturns()) {
            // Without them RabbitMQ drops a message for a missing queue and says nothing
            throw new IllegalStateException("The outbox needs spring.rabbitmq.publisher-confirm-type=correlated"
                    + " and spring.rabbitmq.publisher-returns=true");
        }
        rabbit = new RabbitTemplate(connections);
        rabbit.setMandatory(true);
        rabbit.setApplicationContext(context);
        rabbit.setObservationEnabled(true);
    }

    /** @return the positions of the messages that arrived in their queue */
    List<Long> send(List<OutboxMessage> messages) {
        if (messages.isEmpty()) {
            return List.of(); // the usual case, every second: no reason to talk to RabbitMQ
        }
        Map<OutboxMessage, CorrelationData> underway = new LinkedHashMap<>();
        try {
            // One channel for the whole batch: RabbitMQ keeps the order within a channel, not between two
            rabbit.invoke(channel -> {
                for (OutboxMessage message : messages) {
                    CorrelationData receipt = new CorrelationData(message.id().toString());
                    rabbit.send("", message.queue(), toRabbit(message), receipt);
                    underway.put(message, receipt);
                }
                return null;
            });
        } catch (AmqpException e) {
            log.warn(
                    "RabbitMQ is not answering, messages stay in the outbox: {}",
                    e.getClass().getSimpleName());
        }
        long deadline = System.nanoTime() + PATIENCE.toNanos();
        List<Long> arrived = new ArrayList<>();
        underway.forEach((message, receipt) -> {
            if (hasArrived(message, receipt, deadline)) {
                arrived.add(message.position());
            }
        });
        return arrived;
    }

    private static boolean hasArrived(OutboxMessage message, CorrelationData receipt, long deadline) {
        try {
            long left = Math.max(0, deadline - System.nanoTime());
            boolean taken = receipt.getFuture().get(left, TimeUnit.NANOSECONDS).ack();
            if (taken && receipt.getReturned() == null) {
                return true;
            }
            log.warn("Message {} stays in the outbox: queue {} did not take it", message.id(), message.queue());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            log.warn("Message {} stays in the outbox: RabbitMQ did not confirm it", message.id());
        }
        return false;
    }

    private static Message toRabbit(OutboxMessage message) {
        return MessageBuilder.withBody(message.data().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(message.id().toString())
                .setType(message.type())
                .setTimestamp(Date.from(message.createdAt()))
                .setHeader(CorrelationId.HEADER, message.correlationId())
                .build();
    }
}
