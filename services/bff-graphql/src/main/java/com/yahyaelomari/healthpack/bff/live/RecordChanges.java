package com.yahyaelomari.healthpack.bff.live;

import com.yahyaelomari.healthpack.bff.access.Login;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Scheduler;

/**
 * Tells the open pages which part of their record changed. It knows only the pages that are connected to this copy of
 * the service, and that is enough, because every copy hears every fact.
 *
 * <p>A page that is slow holds up nobody. Whatever it hasn't taken yet waits once for each part and not once for each
 * change, because the page reads the whole part again anyway.
 */
@Component
public class RecordChanges {

    private record Change(UUID patientId, RecordPart part) {}

    private record OpenPage(String subject, Sinks.Empty<Void> end) {}

    private final LiveProperties settings;
    private final Scheduler timer;
    private final Sinks.Many<Change> news = Sinks.many().multicast().directBestEffort();
    private final Sinks.Empty<Void> shutdown = Sinks.empty();
    /** The oldest first. Only touched while holding its lock. */
    private final List<OpenPage> pages = new ArrayList<>();

    public RecordChanges(LiveProperties settings, Scheduler timer, MeterRegistry meters) {
        this.settings = settings;
        this.timer = timer;
        Gauge.builder("healthpack.live.pages", this, RecordChanges::openPages)
                .description("Pages that are connected and hear of changes")
                .register(meters);
    }

    /**
     * What changes in a record from now on. It ends when the login does, and at the latest after the longest time. The
     * page then connects again, with a new token if it needs one.
     *
     * @param visible the parts that this login may see
     */
    public Flux<RecordPart> of(UUID patientId, Set<RecordPart> visible, Login login) {
        return Flux.using(
                () -> enter(login.subject()),
                page -> Flux.fromIterable(visible)
                        .flatMap(part -> newsOf(new Change(patientId, part)), visible.size(), 1)
                        .takeUntilOther(Mono.firstWithSignal(
                                page.end().asMono(), shutdown.asMono(), Mono.delay(timeFor(login), timer))),
                this::leave);
    }

    /** One at a time, because the sink refuses what comes from two threads at once. Nobody behind it ever waits. */
    public synchronized void changed(UUID patientId, RecordPart part) {
        news.tryEmitNext(new Change(patientId, part));
    }

    /** For what another service still has to do before the page can see it. */
    public void changedAfter(Duration time, UUID patientId, RecordPart part) {
        timer.schedule(() -> changed(patientId, part), time.toMillis(), TimeUnit.MILLISECONDS);
    }

    /**
     * For the moment when nobody knows what was missed. A page that connects again reads everything again, so this is
     * all it takes.
     */
    public void letAllConnectAgain() {
        List<OpenPage> all;
        synchronized (pages) {
            all = List.copyOf(pages);
        }
        all.forEach(RecordChanges::end);
    }

    /** Before the web server stops, because that waits for every connection to end by itself. */
    @EventListener(ContextClosedEvent.class)
    void stop() {
        shutdown.tryEmitEmpty();
    }

    int openPages() {
        synchronized (pages) {
            return pages.size();
        }
    }

    private Flux<RecordPart> newsOf(Change change) {
        return news.asFlux().filter(change::equals).map(Change::part).onBackpressureLatest();
    }

    private Duration timeFor(Login login) {
        Instant tokenEnds = login.expiresAt();
        if (tokenEnds == null) {
            return settings.longest();
        }
        Duration left = Duration.between(Instant.now(), tokenEnds);
        if (left.isNegative()) {
            return Duration.ZERO;
        }
        return left.compareTo(settings.longest()) < 0 ? left : settings.longest();
    }

    private OpenPage enter(String subject) {
        OpenPage page = new OpenPage(subject, Sinks.empty());
        List<OpenPage> tooMany;
        synchronized (pages) {
            pages.add(page);
            List<OpenPage> theirs = pages.stream()
                    .filter(open -> open.subject().equals(subject))
                    .toList();
            tooMany = theirs.subList(0, Math.max(0, theirs.size() - settings.pagesPerLogin()));
        }
        tooMany.forEach(RecordChanges::end); // without the lock, because each of them leaves now
        return page;
    }

    private void leave(OpenPage page) {
        synchronized (pages) {
            pages.remove(page);
        }
    }

    private static void end(OpenPage page) {
        page.end().tryEmitEmpty();
    }
}
