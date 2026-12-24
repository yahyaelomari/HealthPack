package com.yahyaelomari.healthpack.billing.service;

import ca.uhn.fhir.context.FhirContext;
import com.yahyaelomari.healthpack.billing.api.dto.AnswerClaimRequest;
import com.yahyaelomari.healthpack.billing.api.dto.ClaimResponse;
import com.yahyaelomari.healthpack.billing.api.dto.SubmitClaimRequest;
import com.yahyaelomari.healthpack.billing.domain.Claim;
import com.yahyaelomari.healthpack.billing.domain.ClaimStatus;
import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import com.yahyaelomari.healthpack.billing.event.InvoiceFacts;
import com.yahyaelomari.healthpack.billing.exception.ClaimNotFoundException;
import com.yahyaelomari.healthpack.billing.exception.InvoiceNotFoundException;
import com.yahyaelomari.healthpack.billing.mapper.ClaimFhirMapper;
import com.yahyaelomari.healthpack.billing.mapper.ClaimMapper;
import com.yahyaelomari.healthpack.billing.repository.ClaimRepository;
import com.yahyaelomari.healthpack.billing.repository.InvoiceRepository;
import com.yahyaelomari.healthpack.billing.repository.PaymentRepository;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.time.Clock;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Asks insurers to pay. A claim and a payment never run at the same time, because the answer decides what is left for the
 * patient. Every change holds the invoice's row, as the payments do.
 */
@Service
@Transactional
@RequiredArgsConstructor
public class ClaimService {

    private static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "submittedAt", "id");

    private final ClaimRepository claims;
    private final InvoiceRepository invoices;
    private final PaymentRepository payments;
    private final InvoiceFacts facts;
    private final ClaimMapper mapper;
    private final ClaimFhirMapper fhirMapper;
    private final FhirContext fhir;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Page<ClaimResponse> ofInvoice(UUID invoiceId, int page, int size) {
        return claims.findByInvoiceId(invoiceId, PageRequest.of(page, size, NEWEST_FIRST))
                .map(mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public String asFhirJson(UUID id) {
        Claim claim = claims.findById(id).orElseThrow(() -> new ClaimNotFoundException(id));
        Invoice invoice = invoices.findById(claim.getInvoiceId()).orElseThrow();
        return fhir.newJsonParser().encodeResourceToString(fhirMapper.toFhir(claim, invoice));
    }

    public ClaimResponse submit(UUID invoiceId, SubmitClaimRequest request) {
        Invoice invoice =
                invoices.findAndHoldById(invoiceId).orElseThrow(() -> new InvoiceNotFoundException(invoiceId));
        invoice.requireIssued();
        if (payments.existsByInvoiceIdAndStatusIn(invoiceId, PaymentStatus.OPEN)) {
            throw new StatusConflictException("The patient is paying invoice " + invoiceId
                    + " right now. If they don't finish, a claim is possible in half an hour");
        }
        if (claims.existsByInvoiceIdAndStatus(invoiceId, ClaimStatus.OPEN)) {
            throw new StatusConflictException(
                    "Invoice " + invoiceId + " has a claim already that waits for its answer");
        }
        Claim claim = claims.saveAndFlush(Claim.builder()
                .invoiceId(invoiceId)
                .insurer(request.insurer())
                .memberNumber(request.memberNumber())
                .submittedAt(clock.instant())
                .build());
        facts.claimSubmitted(invoice, claim);
        return mapper.toResponse(claim);
    }

    /** What the insurer pays, the patient doesn't have to. If nothing is left, the invoice is paid. */
    public ClaimResponse answer(UUID id, AnswerClaimRequest answer) {
        UUID invoiceId = claims.findInvoiceIdOf(id).orElseThrow(() -> new ClaimNotFoundException(id));
        Invoice invoice = invoices.findAndHoldById(invoiceId).orElseThrow();
        Claim claim = claims.findById(id).orElseThrow();
        claim.answer(answer.decision(), answer.coveredCents(), answer.reason(), clock.instant());
        facts.claimAnswered(invoice, claim);
        if (claim.getStatus() == ClaimStatus.ACCEPTED && invoice.cover(claim.getCoveredCents())) {
            facts.paid(invoice);
        }
        return mapper.toResponse(claims.saveAndFlush(claim));
    }
}
