package com.yahyaelomari.healthpack.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.notification.api.dto.PreferenceResponse;
import com.yahyaelomari.healthpack.notification.api.dto.SetPreferenceRequest;
import com.yahyaelomari.healthpack.notification.config.NotificationProperties;
import com.yahyaelomari.healthpack.notification.repository.NotificationPreferenceRepository;
import com.yahyaelomari.healthpack.notification.support.AbstractIntegrationTest;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;

@DataJpaTest(properties = "healthpack.notification.defaults.time-zone=Europe/Paris")
@EnableConfigurationProperties(NotificationProperties.class)
@Import(PreferenceService.class)
class PreferenceServiceTest extends AbstractIntegrationTest {

    @Autowired
    private PreferenceService preferenceService;

    @Autowired
    private NotificationPreferenceRepository preferences;

    @Autowired
    private TestEntityManager entityManager;

    private final UUID patientId = UUID.randomUUID();

    @Test
    void someoneWhoChangedNothingHasTheDefaultsAndNoRow() {
        assertThat(preferenceService.find(patientId))
                .isEqualTo(
                        new PreferenceResponse(true, false, LocalTime.of(22, 0), LocalTime.of(7, 0), "Europe/Paris"));
        assertThat(preferences.findById(patientId)).isEmpty();
    }

    @Test
    void aChangeIsKeptAndCanBeChangedAgain() {
        preferenceService.set(patientId, new SetPreferenceRequest(false, false, null, null, "Africa/Casablanca"));
        entityManager.flush();
        entityManager.clear();
        assertThat(preferenceService.find(patientId))
                .isEqualTo(new PreferenceResponse(false, false, null, null, "Africa/Casablanca"));

        LocalTime nine = LocalTime.of(21, 0);
        LocalTime eight = LocalTime.of(8, 0);
        preferenceService.set(patientId, new SetPreferenceRequest(true, true, nine, eight, "UTC"));
        entityManager.flush();
        entityManager.clear();
        assertThat(preferenceService.find(patientId)).isEqualTo(new PreferenceResponse(true, true, nine, eight, "UTC"));
    }
}
