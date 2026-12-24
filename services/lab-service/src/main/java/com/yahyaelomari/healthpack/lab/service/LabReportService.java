package com.yahyaelomari.healthpack.lab.service;

import static com.yahyaelomari.healthpack.lab.hl7.UnusableReportException.wrong;

import ca.uhn.hl7v2.AcknowledgmentCode;
import ca.uhn.hl7v2.model.Message;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.lab.domain.CriticalLimit;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.LabResult;
import com.yahyaelomari.healthpack.lab.domain.OrderStatus;
import com.yahyaelomari.healthpack.lab.event.CriticalValues;
import com.yahyaelomari.healthpack.lab.event.LabOrderFacts;
import com.yahyaelomari.healthpack.lab.event.LabReportPdf;
import com.yahyaelomari.healthpack.lab.hl7.LabMessages;
import com.yahyaelomari.healthpack.lab.hl7.LabReport;
import com.yahyaelomari.healthpack.lab.hl7.LabReport.ReportedOrder;
import com.yahyaelomari.healthpack.lab.hl7.LabReport.ReportedValue;
import com.yahyaelomari.healthpack.lab.hl7.UnusableReportException;
import com.yahyaelomari.healthpack.lab.repository.CriticalLimits;
import com.yahyaelomari.healthpack.lab.repository.LabOrderRepository;
import com.yahyaelomari.healthpack.lab.repository.LabResultRepository;
import com.yahyaelomari.healthpack.lab.repository.ReceivedMessages;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import jakarta.annotation.Nullable;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/** Puts what a laboratory reports into the record: the whole message, or nothing of it. */
@Slf4j
@Service
@RequiredArgsConstructor
public class LabReportService {

    private static final int MOST_TESTS = 100; // terminology-service answers for this many at once

    private final LabMessages messages;
    private final CodeLookup codes;
    private final LabOrderRepository orders;
    private final LabResultRepository results;
    private final ReceivedMessages received;
    private final CriticalLimits criticalLimits;
    private final LabOrderFacts facts;
    private final CriticalValues criticalValues;
    private final LabReportPdf pdf;
    private final TransactionOperations transaction;

    /**
     * @param sender the login of the laboratory
     * @return the HL7 answer, which says whether the message is in the record now
     */
    public String receive(String sender, String text) {
        Message message = messages.parse(text);
        try {
            LabReport report = messages.read(message);
            Map<String, CodedConcept> tests = testsIn(report);
            // Looking up the codes is over before this transaction starts, so it doesn't wait for another service
            transaction.executeWithoutResult(status -> save(sender, report, tests));
            return messages.answer(message, AcknowledgmentCode.AA, null);
        } catch (UnusableReportException e) {
            // The reason names orders and tests, so it goes to the laboratory only
            log.warn("Refused a message of the laboratory {} ({})", sender, e.getAnswer());
            return messages.answer(message, e.getAnswer(), e.getMessage());
        }
    }

    private void save(String sender, LabReport report, Map<String, CodedConcept> tests) {
        if (!received.add(sender, report)) {
            // Only now, because add() has waited for a copy of the service that was saving the same message
            if (!isInTheRecord(report)) {
                throw wrong("MSH-10: this control ID was used before for another message");
            }
            log.info("A message of the laboratory {} arrived again, it is already in the record", sender);
            return;
        }
        // Always in the same order, so that two messages can't wait for each other
        report.orders().stream()
                .sorted(Comparator.comparing(ReportedOrder::orderId))
                .forEach(reported -> save(reported, tests));
    }

    /** Whoever hears that everything is in the record never sends it again. So the number alone isn't enough. */
    private boolean isInTheRecord(LabReport report) {
        return report.orders().stream().allMatch(order -> {
            List<LabResult> saved = results.findByLabOrderIdOrderByCode(order.orderId());
            return saved.size() == order.values().size()
                    && order.values().stream()
                            .allMatch(value -> saved.stream().anyMatch(result -> isTheSame(value, result)));
        });
    }

    private static boolean isTheSame(ReportedValue value, LabResult saved) {
        return value.code().equals(saved.getCode())
                && value.unit().equals(saved.getUnit())
                && value.value().compareTo(saved.getValue()) == 0;
    }

    private void save(ReportedOrder reported, Map<String, CodedConcept> tests) {
        LabOrder order = orders.findAndHoldById(reported.orderId())
                .orElseThrow(() -> wrong("Order " + reported.orderId() + " doesn't exist"));
        // Two mixed up tubes are found here, before someone is treated for the illness of another
        if (!order.getPatientId().equals(reported.patientId())) {
            throw wrong("Order " + reported.orderId() + " is for another patient");
        }
        if (order.getStatus() != OrderStatus.ORDERED) {
            throw wrong("Order " + reported.orderId() + " is " + order.getStatus() + " and takes no more results");
        }
        order.markResulted();
        List<CriticalLimit> limits = criticalLimits.of(tests.keySet());
        List<LabResult> saved = results.saveAll(reported.values().stream()
                .map(value -> resultOf(order, value, tests.get(value.code()), limitOf(value, limits)))
                .toList());
        facts.finalized(order);
        pdf.request(order, saved);
        saved.stream().filter(LabResult::isCritical).forEach(result -> criticalValues.found(order, result));
    }

    private Map<String, CodedConcept> testsIn(LabReport report) {
        Set<String> reported = report.orders().stream()
                .flatMap(order -> order.values().stream())
                .map(ReportedValue::code)
                .collect(Collectors.toSet());
        if (reported.size() > MOST_TESTS) {
            throw wrong("More than " + MOST_TESTS + " different tests in one message");
        }
        Map<String, CodedConcept> known = codes.find(Set.of(ConceptCategory.MEASUREMENT), reported);
        List<String> unknown = reported.stream()
                .filter(code -> !known.containsKey(code))
                .sorted()
                .toList();
        if (!unknown.isEmpty()) {
            throw wrong("Unknown tests: " + String.join(", ", unknown));
        }
        return known;
    }

    /** Only in the same unit: 6 mmol/L of glucose is normal, and 6 mg/dL is deadly. */
    @Nullable
    private static CriticalLimit limitOf(ReportedValue reported, List<CriticalLimit> limits) {
        return limits.stream()
                .filter(limit ->
                        limit.code().equals(reported.code()) && limit.unit().equals(reported.unit()))
                .findFirst()
                .orElse(null);
    }

    private static LabResult resultOf(
            LabOrder order, ReportedValue reported, CodedConcept test, @Nullable CriticalLimit limit) {
        return LabResult.builder()
                .labOrderId(order.getId())
                .patientId(order.getPatientId())
                .code(test.code())
                .display(test.display())
                .value(reported.value())
                .unit(reported.unit())
                .referenceLow(reported.low())
                .referenceHigh(reported.high())
                .flag(LabResult.judge(reported.value(), reported.low(), reported.high(), limit, reported.flag()))
                .measuredAt(reported.measuredAt())
                .build();
    }
}
