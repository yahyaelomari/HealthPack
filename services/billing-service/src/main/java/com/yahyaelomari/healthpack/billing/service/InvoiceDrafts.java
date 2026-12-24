package com.yahyaelomari.healthpack.billing.service;

import com.yahyaelomari.healthpack.billing.config.BillingProperties;
import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.grpc.Visit;
import com.yahyaelomari.healthpack.billing.grpc.VisitClient;
import com.yahyaelomari.healthpack.billing.repository.InvoiceRepository;
import com.yahyaelomari.healthpack.billing.repository.PriceRepository;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** Starts the invoice of a finished visit. An administrator completes and issues it. */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvoiceDrafts {

    private final InvoiceRepository invoices;
    private final PriceRepository prices;
    private final VisitClient visits;
    private final BillingProperties settings;

    /**
     * Does nothing the second time. There is no transaction here: only the last step changes something, and the call to
     * clinical-service before it must not hold a database connection.
     */
    public void startFor(UUID encounterId) {
        // Saves the call. It proves nothing, because another copy of the service can be at the same point right now
        if (invoices.existsByEncounterId(encounterId)) {
            return;
        }
        Optional<Visit> visit = visits.find(encounterId);
        if (visit.isEmpty()) {
            // Waiting won't make it appear, and the visits behind this one can't wait either
            log.error("Visit {} gets no invoice: clinical-service doesn't know it", encounterId);
            return;
        }
        Invoice draft = draftOf(encounterId, visit.get());
        try {
            invoices.saveAndFlush(draft);
        } catch (DataIntegrityViolationException e) {
            // This is the proof: the database takes one invoice for each visit
            if (!invoices.existsByEncounterId(encounterId)) {
                throw e;
            }
            log.info("Another copy of this service was quicker with the invoice of visit {}", encounterId);
        }
    }

    private Invoice draftOf(UUID encounterId, Visit visit) {
        Invoice draft = Invoice.builder()
                .encounterId(encounterId)
                .patientId(visit.patientId())
                .currency(settings.currency())
                .build();
        Optional.ofNullable(visit.type())
                .flatMap(prices::findByVisitType)
                .ifPresentOrElse(
                        price -> draft.addLine(price, 1),
                        // An administrator sees the empty draft. Without one, nobody would miss the money
                        () -> log.warn("Visit {} has a type without a price, so its invoice is empty", encounterId));
        return draft;
    }
}
