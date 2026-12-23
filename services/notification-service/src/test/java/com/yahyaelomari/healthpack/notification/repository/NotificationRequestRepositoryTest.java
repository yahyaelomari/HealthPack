package com.yahyaelomari.healthpack.notification.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.notification.domain.NotificationRequest;
import com.yahyaelomari.healthpack.notification.domain.NotificationTemplate;
import com.yahyaelomari.healthpack.notification.domain.Priority;
import com.yahyaelomari.healthpack.notification.domain.RecipientType;
import com.yahyaelomari.healthpack.notification.support.AbstractIntegrationTest;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.data.domain.Limit;

@DataJpaTest
class NotificationRequestRepositoryTest extends AbstractIntegrationTest {

    private static final Instant NOON = Instant.parse("2099-01-05T12:00:00Z");

    @Autowired
    private NotificationRequestRepository requests;

    @Test
    void whatIsCriticalGoesFirstAndThenWhatHasWaitedLongest() {
        UUID late = save(Priority.ROUTINE, NOON.minusSeconds(10));
        UUID early = save(Priority.ROUTINE, NOON.minusSeconds(3600));
        UUID critical = save(Priority.CRITICAL, NOON);
        save(Priority.CRITICAL, NOON.plusSeconds(1)); // not due yet

        assertThat(requests.findDue(NOON, Limit.of(10))).containsExactly(critical, early, late);
        assertThat(requests.findDue(NOON, Limit.of(1))).containsExactly(critical);
    }

    private UUID save(Priority priority, Instant dueAt) {
        return requests.saveAndFlush(NotificationRequest.builder()
                        .dedupeKey(UUID.randomUUID().toString())
                        .recipientType(RecipientType.PATIENT)
                        .recipientId(UUID.randomUUID())
                        .template(NotificationTemplate.APPOINTMENT_BOOKED)
                        .priority(priority)
                        .acceptedAt(dueAt)
                        .build())
                .getId();
    }
}
