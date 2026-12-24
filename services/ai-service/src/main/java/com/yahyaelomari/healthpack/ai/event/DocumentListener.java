package com.yahyaelomari.healthpack.ai.event;

import com.yahyaelomari.healthpack.ai.service.DocumentIndex;
import com.yahyaelomari.healthpack.common.kafka.FactReader;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Reads each new document, if its patient allows it. When something is down, Kafka brings the fact again. */
@Component
@RequiredArgsConstructor
public class DocumentListener {

    private final FactReader facts;
    private final DocumentIndex index;

    @KafkaListener(id = "documents", idIsGroup = false, topicPattern = "${healthpack.ai.documents.topic-pattern}")
    public void onFact(ConsumerRecord<String, String> message) {
        facts.read(message, "document.stored", stored -> index.read(stored.idOf("patientId"), stored.subject()));
    }
}
