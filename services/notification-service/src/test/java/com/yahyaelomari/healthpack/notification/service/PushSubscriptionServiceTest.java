package com.yahyaelomari.healthpack.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.notification.api.dto.SubscribeRequest;
import com.yahyaelomari.healthpack.notification.config.WebPushProperties;
import com.yahyaelomari.healthpack.notification.domain.PushSubscription;
import com.yahyaelomari.healthpack.notification.exception.PushIsOffException;
import com.yahyaelomari.healthpack.notification.exception.PushSubscriptionNotFoundException;
import com.yahyaelomari.healthpack.notification.exception.UnknownPushServiceException;
import com.yahyaelomari.healthpack.notification.repository.PushSubscriptionRepository;
import com.yahyaelomari.healthpack.notification.support.AbstractIntegrationTest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@DataJpaTest(
        properties = {
            "healthpack.notification.web-push.public-key=the-public-key",
            "healthpack.notification.web-push.private-key=not-used-here"
        })
@EnableConfigurationProperties(WebPushProperties.class)
class PushSubscriptionServiceTest extends AbstractIntegrationTest {

    private static final Instant NOON = Instant.parse("2099-01-05T12:00:00Z");

    @Autowired
    private PushSubscriptionRepository repository;

    @Autowired
    private WebPushProperties settings;

    @MockitoBean
    private PatientAccess patientAccess;

    private final UUID patient = UUID.randomUUID();

    @Test
    void aBrowserThatSubscribesAgainKeepsItsId() {
        UUID first = subscribe(patient, "https://fcm.googleapis.com/a", 0);
        UUID again = subscribe(patient, "https://fcm.googleapis.com/a", 1);

        assertThat(again).isEqualTo(first);
        assertThat(repository.findByPatientIdOrderByCreatedAtDesc(patient)).hasSize(1);
    }

    @Test
    void aSharedBrowserBelongsToWhoeverUsedItLast() {
        UUID somebodyElse = UUID.randomUUID();
        subscribe(patient, "https://fcm.googleapis.com/shared", 0);
        subscribe(somebodyElse, "https://fcm.googleapis.com/shared", 1);

        assertThat(repository.existsByPatientId(patient)).isFalse();
        assertThat(repository.existsByPatientId(somebodyElse)).isTrue();
    }

    @Test
    void theOldestBrowserMakesRoom() {
        for (int i = 0; i <= PushSubscriptionService.MOST_BROWSERS; i++) {
            subscribe(patient, "https://fcm.googleapis.com/" + i, i);
        }

        List<PushSubscription> left = repository.findByPatientIdOrderByCreatedAtDesc(patient);
        assertThat(left).hasSize(PushSubscriptionService.MOST_BROWSERS);
        assertThat(left).extracting(PushSubscription::getEndpoint).doesNotContain("https://fcm.googleapis.com/0");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://fcm.googleapis.com/x", // not encrypted
                "https://localhost/x",
                "https://169.254.169.254/latest/meta-data",
                "https://fcm.googleapis.com.evil.test/x",
                "https://evilpush.services.mozilla.com/x", // the dot before the name is missing
                "https://fcm.googleapis.com@evil.test/x",
                "https://user@fcm.googleapis.com/x",
                "https://fcm.googleapis.com:8443/x",
                "https:/x",
                "not an address"
            })
    void thisServiceCannotBeSentToAnotherAddress(String endpoint) {
        PushSubscriptionService service = serviceAt(NOON);
        SubscribeRequest request = request(patient, endpoint);

        assertThatThrownBy(() -> service.subscribe(request)).isInstanceOf(UnknownPushServiceException.class);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://updates.push.services.mozilla.com/wpush/v2/x",
                "https://web.push.apple.com/x",
                "https://db5p.notify.windows.com:443/w/?token=x"
            })
    void theOtherBrowsersAreWelcomeToo(String endpoint) {
        assertThat(subscribe(patient, endpoint, 0)).isNotNull();
    }

    @Test
    void onlyTheirOwnSubscriptionCanBeEnded() {
        UUID id = subscribe(patient, "https://fcm.googleapis.com/a", 0);
        PushSubscriptionService service = serviceAt(NOON);

        when(patientAccess.allows(patient)).thenReturn(false);
        assertThatThrownBy(() -> service.unsubscribe(id)).isInstanceOf(PushSubscriptionNotFoundException.class);
        when(patientAccess.allows(patient)).thenReturn(true);
        service.unsubscribe(id);

        assertThat(repository.existsByPatientId(patient)).isFalse();
    }

    @Test
    void theKeyIsGivenOutWhenThereIsOne() {
        WebPushProperties noKey = new WebPushProperties("", "", settings.subject(), settings.services());
        PushSubscriptionService off = new PushSubscriptionService(repository, patientAccess, noKey, Clock.systemUTC());

        assertThat(serviceAt(NOON).key().publicKey()).isEqualTo("the-public-key");
        assertThatThrownBy(off::key).isInstanceOf(PushIsOffException.class);
    }

    private UUID subscribe(UUID patientId, String endpoint, int minute) {
        return serviceAt(NOON.plus(Duration.ofMinutes(minute)))
                .subscribe(request(patientId, endpoint))
                .id();
    }

    private PushSubscriptionService serviceAt(Instant now) {
        return new PushSubscriptionService(repository, patientAccess, settings, Clock.fixed(now, ZoneOffset.UTC));
    }

    private static SubscribeRequest request(UUID patientId, String endpoint) {
        return new SubscribeRequest(patientId, endpoint, new SubscribeRequest.Keys("public", "secret"));
    }
}
