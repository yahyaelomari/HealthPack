package com.yahyaelomari.healthpack.ai.service;

import com.yahyaelomari.healthpack.ai.exception.UnavailableException;
import com.yahyaelomari.healthpack.ai.repository.ReadAgainList;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Reads the documents of a patient once more after a withdrawal has erased them. Usually that ends at once, because the
 * patient doesn't allow it. But when they have allowed it again before the withdrawal was handled, their documents may
 * have been read already, and then they were erased with everything else.
 *
 * <p>An entry stays until its documents are read. So when this service stops in the middle, the next run goes on.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReadAgainJob {

    private static final int BATCH = 50;

    /** Well under the lock's 15 minutes, because the last patient can take some more. The rest is for the next run. */
    private static final Duration LONGEST_RUN = Duration.ofMinutes(5);

    /** What is down is rarely back within a minute, and each try costs calls to others. */
    private static final Duration AFTER_A_FAILURE = Duration.ofMinutes(10);

    private final ReadAgainList list;
    private final DocumentIndex index;

    /**
     * In one copy of the service at a time, so that nobody pays Voyage twice. If two ever read the same document, one
     * replaces what the other has saved.
     */
    @Scheduled(
            initialDelayString = "${healthpack.ai.read-again-interval}",
            fixedRateString = "${healthpack.ai.read-again-interval}")
    @SchedulerLock(name = "read-again", lockAtMostFor = "15m")
    public void readAllDue() {
        long end = System.nanoTime() + LONGEST_RUN.toNanos();
        for (ReadAgainList.Entry entry : list.due(BATCH)) {
            if (System.nanoTime() - end > 0) {
                return;
            }
            read(entry);
        }
    }

    /** One patient whose documents can't be read must not hold up the others. */
    private void read(ReadAgainList.Entry entry) {
        try {
            index.readAll(entry.patientId());
            list.remove(entry);
        } catch (UnavailableException e) {
            putOff(entry, e.getMessage());
        } catch (RuntimeException e) {
            // Not its text, which can quote a document
            putOff(entry, e.getClass().getSimpleName());
        }
    }

    private void putOff(ReadAgainList.Entry entry, String problem) {
        log.warn("The documents of patient {} are read later: {}", entry.patientId(), problem);
        list.putOff(entry, AFTER_A_FAILURE);
    }
}
