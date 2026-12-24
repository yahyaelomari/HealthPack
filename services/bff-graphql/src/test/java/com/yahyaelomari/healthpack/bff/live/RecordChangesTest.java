package com.yahyaelomari.healthpack.bff.live;

import static com.yahyaelomari.healthpack.bff.live.RecordPart.APPOINTMENTS;
import static com.yahyaelomari.healthpack.bff.live.RecordPart.LAB_VALUES;
import static com.yahyaelomari.healthpack.bff.live.RecordPart.TIMELINE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.yahyaelomari.healthpack.bff.access.Login;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.reactivestreams.Subscription;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.BaseSubscriber;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

/** The part between Kafka and the connections, without either. */
class RecordChangesTest {

    private static final Set<RecordPart> ALL = EnumSet.allOf(RecordPart.class);

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final RecordChanges changes =
            new RecordChanges(settings(Duration.ofMinutes(30)), Schedulers.parallel(), meters);
    private final UUID patient = UUID.randomUUID();

    @Test
    void aPageHearsOfItsOwnRecordAndOfThePartsItMaySee() {
        Page all = open(ALL, login("a"));
        Page some = open(Set.of(LAB_VALUES), login("b"));

        changes.changed(UUID.randomUUID(), TIMELINE);
        changes.changed(patient, TIMELINE);
        changes.changed(patient, LAB_VALUES);

        assertThat(all.heard).containsExactly(TIMELINE, LAB_VALUES);
        assertThat(some.heard).containsExactly(LAB_VALUES);
    }

    /** A thousand changes while a page isn't reading are at most a few for it, and nobody waits for it. */
    @Test
    void aSlowPageGetsTheLatestNewsOfEachPartAndHoldsUpNobody() {
        Page slow = new Page(0);
        changes.of(patient, ALL, login("slow")).subscribe(slow);
        Page quick = open(ALL, login("quick"));

        for (int i = 0; i < 1000; i++) {
            changes.changed(patient, TIMELINE);
            changes.changed(patient, APPOINTMENTS);
        }

        assertThat(quick.heard).hasSize(2000);
        assertThat(slow.heard).isEmpty();
        slow.request(Long.MAX_VALUE);
        // One waits as the latest, and one was on its way already
        assertThat(slow.heard).hasSizeBetween(2, 4).contains(TIMELINE, APPOINTMENTS);
    }

    @Test
    void theSixthPageOfALoginEndsTheOldestOne() {
        List<Page> theirs =
                List.of(1, 2, 3, 4, 5).stream().map(_ -> open(ALL, login("a"))).toList();
        Page ofAnother = open(ALL, login("b"));

        Page sixth = open(ALL, login("a"));

        assertThat(theirs).extracting(page -> page.ended).containsExactly(true, false, false, false, false);
        assertThat(sixth.ended).isFalse();
        assertThat(ofAnother.ended).isFalse();
        assertThat(pages()).isEqualTo(6);
    }

    @Test
    void aPageEndsWithItsLogin() {
        Page soon = open(ALL, new Login("a", Set.of(), Instant.now().plusMillis(300)));
        Page over = open(ALL, new Login("a", Set.of(), Instant.now().minusSeconds(30)));
        Page later = open(ALL, new Login("a", Set.of(), Instant.now().plusSeconds(300)));

        await().atMost(Duration.ofSeconds(5)).until(() -> soon.ended && over.ended);
        assertThat(later.ended).isFalse();
        assertThat(pages()).isEqualTo(1);
    }

    @Test
    void aPageEndsAfterTheLongestTimeEvenIfTheLoginGoesOn() {
        RecordChanges shortOnes =
                new RecordChanges(settings(Duration.ofMillis(200)), Schedulers.parallel(), new SimpleMeterRegistry());
        Page page = new Page(Long.MAX_VALUE);

        shortOnes
                .of(patient, ALL, new Login("a", Set.of(), Instant.now().plusSeconds(300)))
                .subscribe(page);

        await().atMost(Duration.ofSeconds(5)).until(() -> page.ended);
    }

    @Test
    void nothingIsLeftOfAPageThatIsGone() {
        Page page = open(ALL, login("a"));
        assertThat(pages()).isEqualTo(1);

        page.cancel();

        assertThat(pages()).isZero();
        assertThat(((Sinks.Many<?>) ReflectionTestUtils.getField(changes, "news")).currentSubscriberCount())
                .isZero();
    }

    @Test
    void whenTheServiceStopsAllPagesEndAndNoNewOneStays() {
        Page before = open(ALL, login("a"));

        changes.stop();
        Page after = open(ALL, login("a"));

        assertThat(before.ended).isTrue();
        assertThat(after.ended).isTrue();
        assertThat(pages()).isZero();
    }

    /** Facts come from Kafka's thread, and a late one from a timer. */
    @Test
    void newsFromSeveralThreadsAllArrives() throws Exception {
        Page page = open(ALL, login("a"));
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 50; i++) {
                threads.submit(() -> {
                    start.await();
                    changes.changed(patient, TIMELINE);
                    return null;
                });
            }
            start.countDown();
        }

        assertThat(page.heard).hasSize(50);
    }

    private Page open(Set<RecordPart> visible, Login login) {
        Page page = new Page(Long.MAX_VALUE);
        changes.of(patient, visible, login).subscribe(page);
        return page;
    }

    private double pages() {
        return meters.get("healthpack.live.pages").gauge().value();
    }

    private static Login login(String subject) {
        return new Login(subject, Set.of(), null);
    }

    private static LiveProperties settings(Duration longest) {
        return new LiveProperties(
                List.of(), Duration.ofSeconds(1), Duration.ofSeconds(1), longest, 5, Duration.ofSeconds(15));
    }

    /** Takes as many as it asked for. */
    private static final class Page extends BaseSubscriber<RecordPart> {

        private final long most;
        private final List<RecordPart> heard = new CopyOnWriteArrayList<>();
        private volatile boolean ended;

        private Page(long most) {
            this.most = most;
        }

        @Override
        protected void hookOnSubscribe(Subscription subscription) {
            if (most > 0) {
                request(most);
            }
        }

        @Override
        protected void hookOnNext(RecordPart part) {
            heard.add(part);
        }

        @Override
        protected void hookOnComplete() {
            ended = true;
        }
    }
}
