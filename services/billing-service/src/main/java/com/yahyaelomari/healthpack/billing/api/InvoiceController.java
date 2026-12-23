package com.yahyaelomari.healthpack.billing.api;

import com.yahyaelomari.healthpack.billing.api.dto.AddLineRequest;
import com.yahyaelomari.healthpack.billing.api.dto.InvoiceResponse;
import com.yahyaelomari.healthpack.billing.api.dto.InvoiceSummaryResponse;
import com.yahyaelomari.healthpack.billing.api.dto.PriceResponse;
import com.yahyaelomari.healthpack.billing.api.dto.VoidInvoiceRequest;
import com.yahyaelomari.healthpack.billing.domain.InvoiceStatus;
import com.yahyaelomari.healthpack.billing.service.InvoiceService;
import com.yahyaelomari.healthpack.common.security.NotYourRecordException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Nobody creates an invoice here: a finished visit does. Every change answers with the invoice as it is now. */
@RestController
@RequestMapping("/api/v1/invoices")
@RequiredArgsConstructor
public class InvoiceController {

    /** Beyond this, the number of rows to skip doesn't fit into what the database driver takes. */
    private static final int LAST_PAGE = 1_000_000;

    private final InvoiceService invoices;
    private final InvoiceAccess access;

    /** Newest first. A patient has to say whose they want, and it has to be their own. */
    @GetMapping
    public Page<InvoiceSummaryResponse> find(
            @RequestParam(required = false) UUID patientId,
            @RequestParam(name = "status", defaultValue = "") Set<InvoiceStatus> statuses,
            @RequestParam(defaultValue = "0") @Min(0) @Max(LAST_PAGE) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            Authentication caller) {
        if (access.isAdmin(caller)) {
            return invoices.all(patientId, statuses, page, size);
        }
        if (!access.isPatient(caller, patientId)) {
            throw new NotYourRecordException();
        }
        return invoices.issuedTo(patientId, statuses, page, size);
    }

    @GetMapping("/{id}")
    public InvoiceResponse findById(@PathVariable UUID id, Authentication caller) {
        return access.findIfAllowed(id, caller);
    }

    /** What can be put on an invoice. */
    @GetMapping("/prices")
    public Page<PriceResponse> prices(
            @RequestParam(defaultValue = "0") @Min(0) @Max(LAST_PAGE) int page,
            @RequestParam(defaultValue = "100") @Min(1) @Max(100) int size) {
        return invoices.prices(page, size);
    }

    @PostMapping("/{id}/lines")
    public InvoiceResponse addLine(@PathVariable UUID id, @Valid @RequestBody AddLineRequest request) {
        return invoices.addLine(id, request.code(), request.quantity());
    }

    @DeleteMapping("/{id}/lines/{lineId}")
    public InvoiceResponse removeLine(@PathVariable UUID id, @PathVariable UUID lineId) {
        return invoices.removeLine(id, lineId);
    }

    /** Gives it the next number and today's date. From now on the patient sees it, and its lines can't change. */
    @PostMapping("/{id}/issue")
    public InvoiceResponse issue(@PathVariable UUID id) {
        return invoices.issue(id);
    }

    /** Nobody has to pay it any more. It stays in the list, and keeps its number if it has one. */
    @PostMapping("/{id}/void")
    public InvoiceResponse markVoid(@PathVariable UUID id, @Valid @RequestBody VoidInvoiceRequest request) {
        return invoices.markVoid(id, request.reason());
    }
}
