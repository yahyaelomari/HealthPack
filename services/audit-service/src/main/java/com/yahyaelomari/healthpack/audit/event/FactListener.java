package com.yahyaelomari.healthpack.audit.event;

import com.yahyaelomari.healthpack.audit.domain.Fact;
import com.yahyaelomari.healthpack.audit.exception.UnreadableFactException;
import com.yahyaelomari.healthpack.audit.repository.UnreadableMessages;
import com.yahyaelomari.healthpack.audit.service.AuditLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads what every service publishes. Kafka is told that a message is done only after it is in the database, so
 * after a crash some come again, and {@link AuditLog} recognises them.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FactListener {

    private final AuditLog auditLog;
    private final UnreadableMessages unreadable;
    private final JsonMapper json;

    /** By a pattern, so a new service is audited without a change here. */
    @KafkaListener(id = "audit", idIsGroup = false, topicPattern = "${healthpack.audit.topic-pattern}")
    public void onFact(ConsumerRecord<String, String> message) {
        try {
            auditLog.append(Fact.read(json, message.value()));
        } catch (UnreadableFactException e) {
            log.error(
                    "Message {} in partition {} of {} is {}",
                    message.offset(),
                    message.partition(),
                    message.topic(),
                    e.getMessage());
            unreadable.keep(message.topic(), message.partition(), message.offset(), message.value(), e.getMessage());
        }
    }
}
