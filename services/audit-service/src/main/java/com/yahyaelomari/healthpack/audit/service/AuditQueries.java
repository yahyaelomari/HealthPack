package com.yahyaelomari.healthpack.audit.service;

import com.yahyaelomari.healthpack.audit.api.dto.AuditCriteria;
import com.yahyaelomari.healthpack.audit.api.dto.AuditEntryResponse;
import com.yahyaelomari.healthpack.audit.domain.AuditEntry;
import com.yahyaelomari.healthpack.audit.repository.AuditEntryRepository;
import com.yahyaelomari.healthpack.audit.repository.AuditSpecifications;
import java.io.IOException;
import java.io.Writer;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

/** Reads the audit log. No transaction over several reads, because an entry never changes. */
@Service
@RequiredArgsConstructor
public class AuditQueries {

    private static final Limit BATCH = Limit.of(500);

    private final AuditEntryRepository entries;

    public Page<AuditEntryResponse> search(AuditCriteria criteria, Pageable pageable) {
        return entries.findAll(AuditSpecifications.fitting(criteria), pageable).map(AuditEntryResponse::of);
    }

    /**
     * Everything that happened to one patient's records, as CSV, oldest first. It is read and written in batches,
     * so a long history doesn't fill the memory.
     */
    public void export(UUID patientId, Reader reader, Writer csv) throws IOException {
        csv.write("time,what,record,who\r\n");
        long position = 0;
        List<AuditEntry> batch;
        do {
            batch = entries.findByPatientIdAndPositionGreaterThanOrderByPosition(patientId, position, BATCH);
            for (AuditEntry entry : batch) {
                csv.write(line(entry, reader));
                position = entry.getPosition();
            }
        } while (batch.size() == BATCH.max());
    }

    private static String line(AuditEntry entry, Reader reader) {
        return Stream.of(
                        entry.getOccurredAt().toString(),
                        entry.getType(),
                        entry.getSubject().toString(),
                        reader.nameFor(entry.getActor()))
                .map(value -> '"' + value.replace("\"", "\"\"") + '"')
                .collect(Collectors.joining(",", "", "\r\n"));
    }

    /**
     * Who gets the export. A patient learns which changes they made themselves, but not the logins of the staff.
     *
     * @param login the reader's own
     */
    public record Reader(String login, boolean staff) {

        String nameFor(String actor) {
            if (actor == null) {
                return "automatic";
            }
            if (staff) {
                return actor;
            }
            return actor.equals(login) ? "you" : "the clinic";
        }
    }
}
