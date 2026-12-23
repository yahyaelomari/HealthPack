package com.yahyaelomari.healthpack.scheduling.hold;

import static org.assertj.core.api.Assertions.assertThat;

import com.redis.testcontainers.RedisContainer;
import com.yahyaelomari.healthpack.scheduling.domain.Slot;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Against a real Redis: the scripts are where a mistake would be. */
class SlotHoldsTest {

    // Started once and never stopped here: Ryuk removes it when the test run ends.
    private static final RedisContainer REDIS = new RedisContainer("redis:8-alpine");

    private static LettuceConnectionFactory connections;

    private final UUID practitionerId = UUID.randomUUID();
    private final String me = UUID.randomUUID().toString();
    private final String someoneElse = UUID.randomUUID().toString();
    private final Slot ten = slot("2099-01-05T10:00:00Z");
    private final Slot eleven = slot("2099-01-05T11:00:00Z");
    private final SlotHolds holds = holdsOf(Duration.ofMinutes(2));

    @BeforeAll
    static void connect() {
        REDIS.start();
        connections = connectionTo(REDIS.getRedisHost(), REDIS.getRedisPort());
    }

    @AfterAll
    static void disconnect() {
        connections.destroy();
    }

    @Test
    void aHeldSlotIsRefusedToOthersUntilItIsReleased() {
        assertThat(holds.hold(practitionerId, ten, me)).isPresent();
        assertThat(holds.hold(practitionerId, ten, someoneElse)).isEmpty();
        assertThat(holds.heldByOthers(practitionerId, List.of(ten, eleven), someoneElse))
                .containsExactly(ten);
        assertThat(holds.heldByOthers(practitionerId, List.of(ten, eleven), me)).isEmpty();

        holds.release(practitionerId, ten, someoneElse); // not theirs to give back
        assertThat(holds.hold(practitionerId, ten, someoneElse)).isEmpty();

        holds.release(practitionerId, ten, me);
        assertThat(holds.hold(practitionerId, ten, someoneElse)).isPresent();
    }

    @Test
    void aLoginHoldsOneSlotAtATime() {
        holds.hold(practitionerId, ten, me);
        holds.hold(practitionerId, eleven, me);

        assertThat(holds.heldByOthers(practitionerId, List.of(ten, eleven), someoneElse))
                .containsExactly(eleven);
    }

    @Test
    void askingAgainDoesNotMakeTheHoldLonger() throws InterruptedException {
        Duration first = holds.hold(practitionerId, ten, me).orElseThrow();
        Thread.sleep(20);

        assertThat(holds.hold(practitionerId, ten, me).orElseThrow()).isLessThan(first);
    }

    @Test
    void aHoldRunsOutByItself() throws InterruptedException {
        holdsOf(Duration.ofMillis(100)).hold(practitionerId, ten, me);
        Thread.sleep(200);

        assertThat(holds.hold(practitionerId, ten, someoneElse)).isPresent();
    }

    @Test
    void whenManyAskAtOnceExactlyOneGetsTheSlot() throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            List<Callable<Boolean>> everyone = IntStream.range(0, 40)
                    .mapToObj(i -> (Callable<Boolean>)
                            () -> holds.hold(practitionerId, ten, "login-" + i).isPresent())
                    .toList();
            int winners = 0;
            for (Future<Boolean> result : pool.invokeAll(everyone)) {
                winners += result.get() ? 1 : 0;
            }
            assertThat(winners).isEqualTo(1);
        }
    }

    @Test
    void withoutRedisNobodyIsStoppedFromBooking() {
        LettuceConnectionFactory nowhere = connectionTo("localhost", 1);
        try {
            SlotHolds broken = new SlotHolds(new StringRedisTemplate(nowhere), Duration.ofMinutes(2));

            assertThat(broken.hold(practitionerId, ten, me)).isPresent();
            assertThat(broken.heldByOthers(practitionerId, List.of(ten), me)).isEmpty();
            broken.release(practitionerId, ten, me);
        } finally {
            nowhere.destroy();
        }
    }

    private static SlotHolds holdsOf(Duration length) {
        return new SlotHolds(new StringRedisTemplate(connections), length);
    }

    private static LettuceConnectionFactory connectionTo(String host, int port) {
        LettuceConnectionFactory factory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(host, port),
                LettuceClientConfiguration.builder()
                        .commandTimeout(Duration.ofSeconds(2))
                        .build());
        factory.afterPropertiesSet();
        factory.start();
        return factory;
    }

    private static Slot slot(String start) {
        Instant from = Instant.parse(start);
        return new Slot(from, from.plusSeconds(1800));
    }
}
