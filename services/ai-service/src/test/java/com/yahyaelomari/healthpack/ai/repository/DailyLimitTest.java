package com.yahyaelomari.healthpack.ai.repository;

import static com.yahyaelomari.healthpack.ai.support.AtOnce.atOnce;
import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.ai.support.AbstractIntegrationTest;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class DailyLimitTest extends AbstractIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 3, 2);

    @Autowired
    private DailyLimit limit;

    private final UUID patient = UUID.randomUUID();

    @Test
    void oneQuestionCountsOnceHoweverOftenItIsTried() {
        UUID question = UUID.randomUUID();

        assertThat(limit.allows(question, patient, TODAY, 1)).isTrue();
        assertThat(limit.allows(question, patient, TODAY, 1)).isTrue();
        assertThat(limit.allows(UUID.randomUUID(), patient, TODAY, 1)).isFalse();
    }

    @Test
    void eachPatientAndEachDayHasItsOwnCount() {
        limit.allows(UUID.randomUUID(), patient, TODAY, 1);

        assertThat(limit.allows(UUID.randomUUID(), UUID.randomUUID(), TODAY, 1)).isTrue();
        assertThat(limit.allows(UUID.randomUUID(), patient, TODAY.plusDays(1), 1))
                .isTrue();
    }

    @Test
    void ofThreeAtTheSameMomentOnlyTheAllowedOnesGetThrough() throws Exception {
        assertThat(atOnce(this::askSomething, this::askSomething, this::askSomething))
                .containsExactlyInAnyOrder(true, true, false);
    }

    private Object askSomething() {
        return limit.allows(UUID.randomUUID(), patient, TODAY, 2);
    }
}
