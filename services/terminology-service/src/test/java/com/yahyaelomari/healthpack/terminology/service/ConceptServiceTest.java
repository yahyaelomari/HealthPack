package com.yahyaelomari.healthpack.terminology.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.benmanes.caffeine.cache.Cache;
import com.yahyaelomari.healthpack.terminology.domain.Category;
import com.yahyaelomari.healthpack.terminology.domain.CodeRef;
import com.yahyaelomari.healthpack.terminology.domain.CodeSystem;
import com.yahyaelomari.healthpack.terminology.domain.Concept;
import com.yahyaelomari.healthpack.terminology.repository.ConceptRepository;
import com.yahyaelomari.healthpack.terminology.support.AbstractIntegrationTest;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** Which of the three places is asked, with a real Redis and a real database. */
@SpringBootTest
class ConceptServiceTest extends AbstractIntegrationTest {

    private static final CodeRef HYPERTENSION = new CodeRef(CodeSystem.ICD10CM, "I10");
    private static final CodeRef HEART_RATE = new CodeRef(CodeSystem.LOINC, "8867-4");
    private static final String KEY = "terminology:concept:ICD10CM:I10";

    @Autowired
    private ConceptService service;

    @Autowired
    private Cache<CodeRef, Concept> local;

    @Autowired
    private MeterRegistry metrics;

    @MockitoSpyBean
    private StringRedisTemplate redis;

    @MockitoSpyBean
    private ConceptRepository database;

    @BeforeEach
    void nothingIsRemembered() {
        local.invalidateAll();
        redis.delete(List.of(KEY, "terminology:concept:LOINC:8867-4"));
        clearInvocations(redis, database);
    }

    @Test
    void theFirstLookupFillsBothLevels() {
        Concept found = service.find(List.of(HYPERTENSION)).get(HYPERTENSION);

        assertThat(found)
                .isEqualTo(new Concept(
                        CodeSystem.ICD10CM, "I10", Category.DIAGNOSIS, "Essential (primary) hypertension", true, null));
        assertThat(local.getIfPresent(HYPERTENSION)).isEqualTo(found);
        assertThat(redis.opsForValue().get(KEY)).contains("Essential (primary) hypertension");
        assertThat(redis.getExpire(KEY)).isBetween(1L, Duration.ofHours(24).toSeconds());
    }

    @Test
    void theSecondLookupAsksNobody() {
        service.find(List.of(HYPERTENSION));
        clearInvocations(redis, database);

        assertThat(service.find(List.of(HYPERTENSION))).containsKey(HYPERTENSION);

        verify(database, never()).find(any());
        verify(redis, never()).opsForValue();
    }

    @Test
    void anotherCopyOfTheServiceFindsItInRedis() {
        service.find(List.of(HYPERTENSION));
        local.invalidateAll();
        clearInvocations(database);

        assertThat(service.find(List.of(HYPERTENSION)).get(HYPERTENSION).display())
                .isEqualTo("Essential (primary) hypertension");

        verify(database, never()).find(any());
    }

    @Test
    void onlyWhatIsMissingIsReadFromTheDatabase() {
        service.find(List.of(HYPERTENSION));
        clearInvocations(database);

        assertThat(service.find(List.of(HYPERTENSION, HEART_RATE))).containsOnlyKeys(HYPERTENSION, HEART_RATE);

        verify(database).find(List.of(HEART_RATE));
    }

    @Test
    void anUnknownCodeIsLookedForAgain() {
        CodeRef unknown = new CodeRef(CodeSystem.ICD10CM, "X00.0");

        assertThat(service.find(List.of(unknown))).isEmpty();
        assertThat(service.find(List.of(unknown))).isEmpty();

        verify(database, org.mockito.Mockito.times(2)).find(List.of(unknown));
    }

    @Test
    void withoutRedisTheDatabaseAnswers() {
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("Redis is down"));
        doThrow(new RedisConnectionFailureException("Redis is down"))
                .when(redis)
                .executePipelined(any(org.springframework.data.redis.core.RedisCallback.class));

        assertThat(service.find(List.of(HYPERTENSION))).containsKey(HYPERTENSION);
    }

    @Test
    void aBrokenEntryInRedisIsReplaced() {
        redis.opsForValue().set(KEY, "not a concept");

        Map<CodeRef, Concept> found = service.find(List.of(HYPERTENSION));

        assertThat(found).containsKey(HYPERTENSION);
        assertThat(redis.opsForValue().get(KEY)).contains("hypertension");
    }

    @Test
    void theHitRateIsMeasured() {
        service.find(List.of(HYPERTENSION));
        double before = hits();

        service.find(List.of(HYPERTENSION));

        assertThat(hits()).isEqualTo(before + 1);
    }

    private double hits() {
        return metrics.get("cache.gets")
                .tag("cache", "concepts")
                .tag("result", "hit")
                .functionCounter()
                .count();
    }
}
