package com.yahyaelomari.healthpack.audit.service;

import com.yahyaelomari.healthpack.audit.domain.AuditEntry;
import com.yahyaelomari.healthpack.audit.domain.AuditHead;
import com.yahyaelomari.healthpack.audit.domain.ChainHash;
import com.yahyaelomari.healthpack.audit.domain.ChainVerification;
import com.yahyaelomari.healthpack.audit.domain.Fact;
import com.yahyaelomari.healthpack.audit.exception.NeverVerifiedException;
import com.yahyaelomari.healthpack.audit.exception.UnreadableFactException;
import com.yahyaelomari.healthpack.audit.repository.AuditEntryRepository;
import com.yahyaelomari.healthpack.audit.repository.AuditHeadRepository;
import com.yahyaelomari.healthpack.audit.repository.ChainVerificationRepository;
import java.time.Clock;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Goes through the whole chain and calculates every hash again. No transaction around it: entries don't change, and
 * a long one would keep the database from cleaning up.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChainVerifier {

    private static final int BATCH = 1000;

    private final AuditEntryRepository entries;
    private final AuditHeadRepository heads;
    private final ChainVerificationRepository verifications;
    private final ChainHash chain;
    private final JsonMapper json;
    private final Clock clock;

    @Scheduled(cron = "${healthpack.audit.verification-cron}")
    @SchedulerLock(name = "audit-verification", lockAtMostFor = "2h")
    public void verifyEveryNight() {
        verify();
    }

    public ChainVerification last() {
        return verifications.findFirstByOrderByIdDesc().orElseThrow(NeverVerifiedException::new);
    }

    public ChainVerification verify() {
        AuditHead head = heads.read(); // what is added from now on is for the next check
        ChainVerification before =
                verifications.findFirstByBrokenAtIsNullOrderByIdDesc().orElse(null);
        long position = 0;
        String hash = AuditHead.START;
        while (position < head.getPosition()) {
            List<AuditEntry> batch = entries.findByPositionBetweenOrderByPosition(
                    position + 1, Math.min(position + BATCH, head.getPosition()));
            if (batch.isEmpty()) {
                return broken(position, hash, "missing");
            }
            for (AuditEntry entry : batch) {
                String problem = problemWith(entry, position, hash, before);
                if (problem != null) {
                    return broken(position, hash, problem);
                }
                position = entry.getPosition();
                hash = entry.getHash();
            }
        }
        if (before != null && before.getEntries() > position) {
            return broken(position, hash, "missing, but it was here at an earlier check");
        }
        if (!ChainHash.same(hash, head.getHash())) {
            return broken(position, hash, "missing, or the noted end of the log was changed");
        }
        return intact(position, hash);
    }

    private String problemWith(AuditEntry entry, long previousPosition, String previousHash, ChainVerification before) {
        if (entry.getPosition() != previousPosition + 1) {
            return "missing";
        }
        if (!isAsRecorded(entry, previousPosition, previousHash)) {
            return "changed";
        }
        // Only someone who has the key can get this far
        return before != null && before.contradicts(entry) ? "another one than at an earlier check" : null;
    }

    /** Makes the entry again from the fact it holds. So a change in the columns for searching is found too. */
    private boolean isAsRecorded(AuditEntry entry, long previousPosition, String previousHash) {
        try {
            Fact fact = Fact.read(json, entry.getEvent());
            return AuditEntry.following(previousPosition, previousHash, fact, entry.getRecordedAt(), chain)
                    .saysTheSameAs(entry);
        } catch (UnreadableFactException e) {
            return false;
        }
    }

    /** The log line leaves this database. With it, one can still show later that the end of the log was cut off. */
    private ChainVerification intact(long position, String hash) {
        log.info("The audit log is intact up to entry {}, which has hash {}", position, hash);
        return verifications.save(ChainVerification.intact(clock.instant(), position, hash));
    }

    private ChainVerification broken(long position, String hash, String problem) {
        log.error("The audit log is broken: entry {} is {}", position + 1, problem);
        return verifications.save(ChainVerification.broken(clock.instant(), position, hash, problem));
    }
}
