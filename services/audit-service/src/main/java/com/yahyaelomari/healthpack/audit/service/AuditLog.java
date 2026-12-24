package com.yahyaelomari.healthpack.audit.service;

import com.yahyaelomari.healthpack.audit.domain.AuditEntry;
import com.yahyaelomari.healthpack.audit.domain.AuditHead;
import com.yahyaelomari.healthpack.audit.domain.ChainHash;
import com.yahyaelomari.healthpack.audit.domain.Fact;
import com.yahyaelomari.healthpack.audit.repository.AuditEntryRepository;
import com.yahyaelomari.healthpack.audit.repository.AuditHeadRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Adds facts to the end of the audit log. */
@Service
@Transactional
@RequiredArgsConstructor
public class AuditLog {

    private final AuditHeadRepository heads;
    private final AuditEntryRepository entries;
    private final ChainHash chain;
    private final Clock clock;

    /** @return false when the fact was in the log already: Kafka can deliver it twice */
    public boolean append(Fact fact) {
        AuditHead head = heads.lock();
        if (entries.existsByEventId(fact.id())) {
            return false;
        }
        // PostgreSQL keeps microseconds. More would be lost, and the hash is over this time too
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        AuditEntry entry = AuditEntry.following(head.getPosition(), head.getHash(), fact, now, chain);
        entries.save(entry);
        head.moveTo(entry);
        return true;
    }
}
