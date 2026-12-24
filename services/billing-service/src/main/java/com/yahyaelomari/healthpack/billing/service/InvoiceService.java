package com.yahyaelomari.healthpack.billing.service;

import com.yahyaelomari.healthpack.billing.api.dto.InvoiceResponse;
import com.yahyaelomari.healthpack.billing.api.dto.InvoiceSummaryResponse;
import com.yahyaelomari.healthpack.billing.api.dto.PriceResponse;
import com.yahyaelomari.healthpack.billing.config.BillingProperties;
import com.yahyaelomari.healthpack.billing.domain.ClaimStatus;
import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.domain.InvoiceStatus;
import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import com.yahyaelomari.healthpack.billing.domain.Price;
import com.yahyaelomari.healthpack.billing.event.InvoiceFacts;
import com.yahyaelomari.healthpack.billing.event.InvoicePdf;
import com.yahyaelomari.healthpack.billing.exception.InvoiceNotFoundException;
import com.yahyaelomari.healthpack.billing.exception.UnknownPriceException;
import com.yahyaelomari.healthpack.billing.mapper.InvoiceMapper;
import com.yahyaelomari.healthpack.billing.repository.ClaimRepository;
import com.yahyaelomari.healthpack.billing.repository.InvoiceNumbers;
import com.yahyaelomari.healthpack.billing.repository.InvoiceRepository;
import com.yahyaelomari.healthpack.billing.repository.PaymentRepository;
import com.yahyaelomari.healthpack.billing.repository.PriceRepository;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import jakarta.annotation.Nullable;
import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Every change holds the invoice's row until it is saved. So a line can't slip into an invoice that is being issued, and
 * of two clicks on "issue" the second one finds an invoice that is issued already.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class InvoiceService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "createdAt", "id");

    private final InvoiceRepository invoices;
    private final PriceRepository prices;
    private final PaymentRepository payments;
    private final ClaimRepository claims;
    private final InvoiceNumbers numbers;
    private final PaymentSaga saga;
    private final TransactionOperations transaction;
    private final InvoiceFacts facts;
    private final InvoicePdf pdf;
    private final InvoiceMapper mapper;
    private final BillingProperties settings;
    private final Clock clock;

    @Transactional(readOnly = true)
    public InvoiceResponse findById(UUID id) {
        return mapper.toResponse(invoices.findById(id).orElseThrow(() -> new InvoiceNotFoundException(id)));
    }

    /**
     * For an administrator, drafts included.
     *
     * @param patientId whose, or null for everyone's
     * @param statuses which ones, or nothing for all
     */
    @Transactional(readOnly = true)
    public Page<InvoiceSummaryResponse> all(@Nullable UUID patientId, Set<InvoiceStatus> statuses, int page, int size) {
        Pageable part = PageRequest.of(page, size, NEWEST_FIRST);
        Page<Invoice> found = patientId == null
                ? invoices.findByStatusIn(orAll(statuses), part)
                : invoices.findByPatientIdAndStatusIn(patientId, orAll(statuses), part);
        return found.map(mapper::toSummary);
    }

    /** What the patient knows of: no draft, and no draft that became void before anyone issued it. */
    @Transactional(readOnly = true)
    public Page<InvoiceSummaryResponse> issuedTo(UUID patientId, Set<InvoiceStatus> statuses, int page, int size) {
        return invoices.findByPatientIdAndStatusInAndNumberIsNotNull(
                        patientId, orAll(statuses), PageRequest.of(page, size, NEWEST_FIRST))
                .map(mapper::toSummary);
    }

    @Transactional(readOnly = true)
    public Page<PriceResponse> prices(int page, int size) {
        return prices.findAll(PageRequest.of(page, size, Sort.by("code"))).map(mapper::toResponse);
    }

    public InvoiceResponse addLine(UUID id, String code, int quantity) {
        Invoice invoice = hold(id);
        Price price = prices.findById(code).orElseThrow(() -> new UnknownPriceException(code));
        invoice.addLine(price, quantity);
        return save(invoice);
    }

    public InvoiceResponse removeLine(UUID id, UUID lineId) {
        Invoice invoice = hold(id);
        invoice.removeLine(lineId);
        return save(invoice);
    }

    public InvoiceResponse issue(UUID id) {
        Invoice invoice = hold(id);
        LocalDate today = LocalDate.ofInstant(clock.instant(), settings.zone());
        // When the invoice refuses, everything is rolled back, and the number with it
        invoice.issue(numbers.next(today.getYear()), today, today.plusDays(settings.paymentDays()));
        facts.issued(invoice);
        pdf.request(invoice);
        return save(invoice);
    }

    /**
     * First closes the page where the patient may be paying right now. No transaction is open meanwhile, because Stripe
     * can take seconds to answer.
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public InvoiceResponse markVoid(UUID id, String reason) {
        saga.closeOpenPaymentOf(id);
        return transaction.execute(_ -> voidUnpaid(id, reason));
    }

    private InvoiceResponse voidUnpaid(UUID id, String reason) {
        Invoice invoice = hold(id);
        if (payments.existsByInvoiceIdAndStatusIn(id, PaymentStatus.OPEN)) {
            throw new StatusConflictException("The patient is paying invoice " + id + " right now. Please try again");
        }
        if (claims.existsByInvoiceIdAndStatus(id, ClaimStatus.OPEN)) {
            throw new StatusConflictException(
                    "An insurer is looking at invoice " + id + ". It can be made void once the claim has its answer");
        }
        invoice.markVoid(reason);
        facts.voided(invoice);
        return save(invoice);
    }

    private Invoice hold(UUID id) {
        return invoices.findAndHoldById(id).orElseThrow(() -> new InvoiceNotFoundException(id));
    }

    private InvoiceResponse save(Invoice invoice) {
        return mapper.toResponse(invoices.saveAndFlush(invoice));
    }

    private static Set<InvoiceStatus> orAll(Set<InvoiceStatus> statuses) {
        return statuses.isEmpty() ? EnumSet.allOf(InvoiceStatus.class) : statuses;
    }
}
