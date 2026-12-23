package com.yahyaelomari.healthpack.chat.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.yahyaelomari.healthpack.chat.support.AbstractIntegrationTest;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;

/** What Redis keeps for a short while: who is connected, and how much somebody sent. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class PresenceTest extends AbstractIntegrationTest {

    private final UUID person = UUID.randomUUID();
    private final UUID somebodyElse = UUID.randomUUID();

    @Autowired
    private Presence presence;

    @Autowired
    private StringRedisTemplate redis;

    @Test
    void eachConnectionCountsForItself() {
        assertThat(presence.seen(person, "phone")).as("came").isTrue();
        assertThat(presence.seen(person, "laptop")).as("came again").isFalse();
        assertThat(presence.seen(person, "phone")).as("still there").isFalse();

        assertThat(presence.gone(person, "phone")).as("left").isFalse();
        assertThat(presence.of(List.of(person, somebodyElse))).isEqualTo(Map.of(person, true, somebodyElse, false));
        assertThat(presence.gone(person, "laptop")).as("left with the last one").isTrue();
        assertThat(presence.of(List.of(person))).isEqualTo(Map.of(person, false));
    }

    /** A phone that loses its network says nothing any more, and neither does a copy of the service that crashed. */
    @Test
    void whoeverGivesNoSignOfLifeIsAwayAfterAWhile() {
        Presence impatient = new Presence(redis, Duration.ofMillis(300));
        impatient.seen(person, "phone");
        assertThat(impatient.of(List.of(person))).containsEntry(person, true);

        await().until(() -> !impatient.of(List.of(person)).get(person));

        assertThat(impatient.seen(person, "phone")).as("back again").isTrue();
    }

    @Test
    void anotherConnectionDoesNotKeepADeadOneAlive() {
        new Presence(redis, Duration.ofMillis(300)).seen(person, "dead");
        presence.seen(person, "alive");

        await().until(() -> presence.gone(person, "alive"));

        assertThat(presence.of(List.of(person))).containsEntry(person, false);
    }

    @Test
    void nobodyIsAskedAboutNobody() {
        assertThat(presence.of(List.of())).isEmpty();
    }

    @Test
    void typingHasALimitOfItsOwn() {
        SendingLimit limit = new SendingLimit(redis, 1);
        String login = person.toString();
        for (int i = 0; i < 60; i++) {
            assertThat(limit.allowsTyping(login)).isTrue();
        }

        assertThat(limit.allowsTyping(login)).isFalse();
        assertThat(limit.allowsMessage(login)).isTrue();
        assertThat(limit.allowsMessage(login)).isFalse();
        assertThat(limit.allowsMessage(somebodyElse.toString())).isTrue();
    }
}
