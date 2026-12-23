package com.yahyaelomari.healthpack.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.notification.api.dto.NotificationResponse;
import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationStatus;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import com.yahyaelomari.healthpack.notification.repository.NotificationRequestRepository;
import com.yahyaelomari.healthpack.notification.support.AbstractIntegrationTest;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;

@DataJpaTest
@Import(NotificationQueryService.class)
class NotificationQueryServiceTest extends AbstractIntegrationTest {

    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 20);

    @Autowired
    private NotificationQueryService notifications;

    @Autowired
    private NotificationRequestRepository requests;

    @Test
    void theListCanBeNarrowedToOneStatus() {
        UUID patientId = UUID.randomUUID();
        requests.saveAndFlush(NotificationRequest.builder()
                .dedupeKey("appointment-booked:1")
                .recipientType(RecipientType.PATIENT)
                .recipientId(patientId)
                .template(NotificationTemplate.APPOINTMENT_BOOKED)
                .priority(Priority.ROUTINE)
                .acceptedAt(Instant.parse("2099-01-05T09:00:00Z"))
                .correlationId("web-app-0001")
                .build());

        assertThat(notifications.find(NotificationStatus.FAILED, FIRST_PAGE)).isEmpty();
        assertThat(notifications.find(null, FIRST_PAGE)).hasSize(1);
        NotificationResponse found = notifications
                .find(NotificationStatus.PENDING, FIRST_PAGE)
                .getContent()
                .getFirst();
        assertThat(found.recipientId()).isEqualTo(patientId);
        assertThat(found.nextAttemptAt()).isEqualTo(Instant.parse("2099-01-05T09:00:00Z"));
        assertThat(found.correlationId()).isEqualTo("web-app-0001");
    }
}
