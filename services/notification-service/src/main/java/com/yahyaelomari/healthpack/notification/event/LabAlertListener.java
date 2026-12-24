package com.yahyaelomari.healthpack.notification.event;

import com.yahyaelomari.healthpack.common.kafka.Fact;
import com.yahyaelomari.healthpack.common.kafka.FactReader;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import com.yahyaelomari.healthpack.notification.exception.AlreadyAcceptedException;
import com.yahyaelomari.healthpack.notification.service.NotificationIntake;
import java.time.Duration;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Turns the fact that a lab value is dangerous into a message for the practitioner who ordered the test. Kafka is told
 * that an alert is done only after the message is in the database, so none gets lost, and some come twice.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LabAlertListener {

    /** Later the practitioner knows from the laboratory's call. The first start of this service also reads old alerts. */
    private static final Duration USEFUL_FOR = Duration.ofDays(1);

    private final FactReader facts;
    private final NotificationIntake intake;

    @KafkaListener(
            id = "lab-alerts",
            idIsGroup = false,
            topicPattern = "${healthpack.notification.lab-alerts.topic-pattern}")
    public void onFact(ConsumerRecord<String, String> message) {
        facts.read(message, "lab-result.critical", this::tellThePractitioner);
    }

    private void tellThePractitioner(Fact alert) {
        String order = alert.subject().toString();
        SendNotification command = new SendNotification(
                // An order gets its results once, all together. Several dangerous ones are one reason to look
                "lab-result-critical:" + order,
                RecipientType.PRACTITIONER,
                alert.idOf("practitionerId"),
                NotificationTemplate.LAB_RESULT_CRITICAL,
                Priority.CRITICAL,
                Map.of(NotificationTemplate.LAB_ORDER, order),
                alert.time().plus(USEFUL_FOR));
        try {
            intake.accept(command);
        } catch (AlreadyAcceptedException _) {
            log.info("Alert {} was already accepted", command.dedupeKey());
        }
    }
}
