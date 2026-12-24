package com.yahyaelomari.healthpack.billing.api;

import com.yahyaelomari.healthpack.billing.api.dto.PaymentPageResponse;
import com.yahyaelomari.healthpack.billing.api.dto.PaymentResponse;
import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import com.yahyaelomari.healthpack.billing.service.PaymentSaga;
import com.yahyaelomari.healthpack.billing.service.PaymentService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** A patient pays on a page of Stripe. The number of a card never comes here. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentSaga saga;
    private final PaymentService payments;
    private final InvoiceAccess access;

    /** Answers with the page where the patient pays. As long as it is open, asking again gives the same one. */
    @PostMapping("/invoices/{id}/payments")
    public PaymentPageResponse start(@PathVariable UUID id, Authentication caller) {
        access.requireOwn(id, caller);
        return saga.start(id);
    }

    /** Every attempt to pay this invoice, newest first. */
    @GetMapping("/invoices/{id}/payments")
    public Page<PaymentResponse> ofInvoice(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") @Min(0) @Max(Paging.LAST_PAGE) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(Paging.MAX_SIZE) int size,
            Authentication caller) {
        access.findIfAllowed(id, caller);
        return payments.ofInvoice(id, page, size);
    }

    /** Newest first. The ones that are FAILED need a person. */
    @GetMapping("/payments")
    public Page<PaymentResponse> all(
            @RequestParam(name = "status", defaultValue = "") Set<PaymentStatus> statuses,
            @RequestParam(defaultValue = "0") @Min(0) @Max(Paging.LAST_PAGE) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(Paging.MAX_SIZE) int size) {
        return payments.all(statuses, page, size);
    }
}
