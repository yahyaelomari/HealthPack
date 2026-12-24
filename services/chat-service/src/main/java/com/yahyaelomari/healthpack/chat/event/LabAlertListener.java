package com.yahyaelomari.healthpack.chat.event;

import com.yahyaelomari.healthpack.chat.live.AlertFrame;
import com.yahyaelomari.healthpack.chat.live.LiveFrames;
import com.yahyaelomari.healthpack.common.kafka.Fact;
import com.yahyaelomari.healthpack.common.kafka.FactReader;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Shows a dangerous lab value to the practitioner who ordered the test, if they are connected. All copies of this
 * service share the work, so one of them reads an alert, and RabbitMQ passes it on to the copy with the connection.
 *
 * <p>Nothing is kept or tried again. The message that has to arrive is the one that notification-service sends.
 */
@Component
@RequiredArgsConstructor
public class LabAlertListener {

    private final FactReader facts;
    private final LiveFrames live;

    @KafkaListener(id = "lab-alerts", idIsGroup = false, topicPattern = "${healthpack.chat.lab-alerts.topic-pattern}")
    public void onFact(ConsumerRecord<String, String> message) {
        facts.read(message, "lab-result.critical", this::showThePractitioner);
    }

    private void showThePractitioner(Fact alert) {
        live.alert(
                alert.idOf("practitionerId"),
                new AlertFrame(alert.id(), alert.subject(), alert.idOf("patientId"), alert.time()));
    }
}
