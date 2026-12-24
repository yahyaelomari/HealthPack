package com.yahyaelomari.healthpack.clinical.service;

import com.yahyaelomari.healthpack.clinical.domain.LabReport;
import com.yahyaelomari.healthpack.clinical.grpc.LabClient;
import com.yahyaelomari.healthpack.clinical.grpc.ReportedTest;
import com.yahyaelomari.healthpack.clinical.repository.EncounterRepository;
import com.yahyaelomari.healthpack.clinical.repository.LabReportRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** Puts it in the timeline when a laboratory has answered. */
@Slf4j
@Service
@RequiredArgsConstructor
public class LabReportService {

    private final LabReportRepository reports;
    private final EncounterRepository encounters;
    private final LabClient lab;

    /**
     * Does nothing the second time. There is no transaction here: only the last step changes something, and the call to
     * lab-service before it must not hold a database connection.
     */
    public void add(UUID labOrderId, UUID encounterId, Instant reportedAt) {
        if (reports.existsById(labOrderId)) {
            return;
        }
        Optional<ReportedTest> reported = lab.reportOf(labOrderId);
        if (reported.isEmpty() || !encounters.existsById(encounterId)) {
            // Waiting won't make it appear, and the reports behind this one can't wait either
            log.error(
                    "The report for lab order {} of visit {} is not in the timeline: {} is unknown",
                    labOrderId,
                    encounterId,
                    reported.isEmpty() ? "the order" : "the visit");
            return;
        }
        ReportedTest test = reported.get();
        reports.save(LabReport.builder()
                .labOrderId(labOrderId)
                .encounterId(encounterId)
                .code(test.code())
                .display(test.display())
                .outcome(test.outcome())
                .reportedAt(reportedAt)
                .build());
    }
}
