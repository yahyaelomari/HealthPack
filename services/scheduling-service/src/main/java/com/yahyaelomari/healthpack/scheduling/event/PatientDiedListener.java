package com.yahyaelomari.healthpack.scheduling.event;

import com.yahyaelomari.healthpack.common.kafka.FactReader;
import com.yahyaelomari.healthpack.scheduling.service.AppointmentService;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Hears that a patient has died, and gives the times of the coming appointments back. */
@Component
@RequiredArgsConstructor
public class PatientDiedListener {

    private final FactReader facts;
    private final AppointmentService appointments;

    @KafkaListener(
            id = "patients-who-died",
            idIsGroup = false,
            topicPattern = "${healthpack.scheduling.patients.topic-pattern}")
    public void onFact(ConsumerRecord<String, String> message) {
        facts.read(message, "patient.died", fact -> appointments.cancelComingOf(fact.subject()));
    }
}
