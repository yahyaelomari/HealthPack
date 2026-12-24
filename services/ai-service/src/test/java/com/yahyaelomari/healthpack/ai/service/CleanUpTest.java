package com.yahyaelomari.healthpack.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.ai.repository.DailyLimit;
import com.yahyaelomari.healthpack.ai.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.ai.support.Stored;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
class CleanUpTest extends AbstractIntegrationTest {

    @Autowired
    private CleanUp cleanUp;

    @Autowired
    private DailyLimit limit;

    @Autowired
    private JdbcClient jdbc;

    @Test
    void questionsAreKeptFor30DaysAndTheCountForOne() {
        Stored stored = new Stored(jdbc);
        UUID patient = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        Instant limitOfTime = Instant.now().minus(Duration.ofDays(30));
        stored.question(patient, "Old", limitOfTime.minusSeconds(60));
        stored.question(other, "Not so old", limitOfTime.plusSeconds(60));
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        limit.allows(UUID.randomUUID(), patient, today.minusDays(1), 30);
        limit.allows(UUID.randomUUID(), other, today, 30);

        cleanUp.deleteOldQuestions();

        assertThat(stored.questionsOf(patient)).isZero();
        assertThat(stored.questionsOf(other)).isEqualTo(1);
        assertThat(stored.countedQuestionsOf(patient)).isZero();
        assertThat(stored.countedQuestionsOf(other)).isEqualTo(1);
    }
}
