package com.yahyaelomari.healthpack.billing.event;

import com.yahyaelomari.healthpack.billing.service.InvoiceDrafts;
import com.yahyaelomari.healthpack.common.kafka.FactReader;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Hears that a visit is over, and starts its invoice. While clinical-service is down, Kafka brings the fact again. */
@Component
@RequiredArgsConstructor
public class FinishedVisitListener {

    private final FactReader facts;
    private final InvoiceDrafts drafts;

    @KafkaListener(
            id = "finished-visits",
            idIsGroup = false,
            topicPattern = "${healthpack.billing.encounters.topic-pattern}")
    public void onFact(ConsumerRecord<String, String> message) {
        facts.read(message, "encounter.finished", fact -> drafts.startFor(fact.subject()));
    }
}
