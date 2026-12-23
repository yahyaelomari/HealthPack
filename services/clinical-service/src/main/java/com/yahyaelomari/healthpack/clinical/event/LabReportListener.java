package com.yahyaelomari.healthpack.clinical.event;

import com.yahyaelomari.healthpack.clinical.service.LabReportService;
import com.yahyaelomari.healthpack.common.kafka.FactReader;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Hears that a laboratory has answered. The fact has IDs only, so lab-service is asked which test it was. While
 * lab-service is down, Kafka brings the fact again and again.
 */
@Component
@RequiredArgsConstructor
public class LabReportListener {

    private final FactReader facts;
    private final LabReportService reports;

    @KafkaListener(
            id = "lab-reports",
            idIsGroup = false,
            topicPattern = "${healthpack.clinical.lab-orders.topic-pattern}")
    public void onFact(ConsumerRecord<String, String> message) {
        facts.read(
                message,
                "lab-result.finalized",
                fact -> reports.add(fact.subject(), fact.idOf("encounterId"), fact.time()));
    }
}
