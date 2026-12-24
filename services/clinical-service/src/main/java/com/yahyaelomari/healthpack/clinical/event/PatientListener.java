package com.yahyaelomari.healthpack.clinical.event;

import com.yahyaelomari.healthpack.clinical.grpc.PatientClient;
import com.yahyaelomari.healthpack.common.kafka.Fact;
import com.yahyaelomari.healthpack.common.kafka.FactReader;
import java.util.Map;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Hears that a patient has left or died, so that nobody starts a visit with them anymore. */
@Component
@RequiredArgsConstructor
public class PatientListener {

    private final FactReader facts;
    private final PatientClient patients;

    @KafkaListener(id = "patients", idIsGroup = false, topicPattern = "${healthpack.clinical.patients.topic-pattern}")
    public void onFact(ConsumerRecord<String, String> message) {
        Consumer<Fact> forget = fact -> patients.forget(fact.subject());
        facts.read(message, Map.of("patient.deactivated", forget, "patient.died", forget));
    }
}
