package com.yahyaelomari.healthpack.scheduling.event;

import com.yahyaelomari.healthpack.common.kafka.Fact;
import com.yahyaelomari.healthpack.common.kafka.FactReader;
import com.yahyaelomari.healthpack.scheduling.grpc.PatientClient;
import com.yahyaelomari.healthpack.scheduling.service.AppointmentService;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Hears that a patient has left or died: nobody books for them anymore, and the times of the dead are given back. */
@Component
@RequiredArgsConstructor
public class PatientListener {

    private final FactReader facts;
    private final PatientClient patients;
    private final AppointmentService appointments;

    @KafkaListener(id = "patients", idIsGroup = false, topicPattern = "${healthpack.scheduling.patients.topic-pattern}")
    public void onFact(ConsumerRecord<String, String> message) {
        facts.read(
                message,
                Map.of("patient.deactivated", fact -> patients.forget(fact.subject()), "patient.died", this::onDeath));
    }

    private void onDeath(Fact death) {
        // First, because an appointment that is booked after the cancelling would stay
        patients.forget(death.subject());
        appointments.cancelComingOf(death.subject());
    }
}
