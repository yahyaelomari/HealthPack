package com.yahyaelomari.healthpack.ai.event;

import com.yahyaelomari.healthpack.ai.service.AssistantMemory;
import com.yahyaelomari.healthpack.ai.service.DocumentIndex;
import com.yahyaelomari.healthpack.ai.service.ReadAgainJob;
import com.yahyaelomari.healthpack.common.kafka.Fact;
import com.yahyaelomari.healthpack.common.kafka.FactReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * A patient allows the assistant, or takes that back.
 *
 * <p>Two readers of the same topic, each with a group of its own, because reading documents can take minutes or wait for
 * Voyage. An erasure waits for nothing but our own database, so it leaves everything else to {@link ReadAgainJob}. The
 * two aren't in order either, so nobody reads documents because a fact says so: what counts is what identity-service
 * says now.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConsentListener {

    private static final String ASSISTANT = "AI_ASSISTANT";

    private final FactReader facts;
    private final DocumentIndex index;
    private final AssistantMemory memory;

    @KafkaListener(id = "consents-granted", idIsGroup = false, topicPattern = "${healthpack.ai.consents.topic-pattern}")
    public void onGranted(ConsumerRecord<String, String> message) {
        facts.read(message, "consent.granted", granted -> {
            if (isAboutTheAssistant(granted)) {
                index.readAll(granted.idOf("patientId"));
            }
        });
    }

    @KafkaListener(
            id = "consents-withdrawn",
            groupId = "${spring.kafka.consumer.group-id}-withdrawals",
            topicPattern = "${healthpack.ai.consents.topic-pattern}")
    public void onWithdrawn(ConsumerRecord<String, String> message) {
        facts.read(message, "consent.withdrawn", withdrawn -> {
            if (isAboutTheAssistant(withdrawn)) {
                memory.eraseAndReadAgain(withdrawn.idOf("patientId"));
                log.info("Everything about patient {} is erased", withdrawn.idOf("patientId"));
            }
        });
    }

    /** The patient decides about other things too, such as emails. */
    private static boolean isAboutTheAssistant(Fact fact) {
        return ASSISTANT.equals(fact.data().path("scope").asString(""));
    }
}
