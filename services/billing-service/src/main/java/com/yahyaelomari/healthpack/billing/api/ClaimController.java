package com.yahyaelomari.healthpack.billing.api;

import com.yahyaelomari.healthpack.billing.api.dto.AnswerClaimRequest;
import com.yahyaelomari.healthpack.billing.api.dto.ClaimResponse;
import com.yahyaelomari.healthpack.billing.api.dto.SubmitClaimRequest;
import com.yahyaelomari.healthpack.billing.service.ClaimService;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** What insurers were asked to pay, and what they answered. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ClaimController {

    private static final String FHIR_JSON = "application/fhir+json";

    private final ClaimService claims;
    private final InvoiceAccess access;

    /** Newest first. */
    @GetMapping("/invoices/{id}/claims")
    public Page<ClaimResponse> ofInvoice(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") @Min(0) @Max(Paging.LAST_PAGE) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(Paging.MAX_SIZE) int size,
            Authentication caller) {
        access.findIfAllowed(id, caller);
        return claims.ofInvoice(id, page, size);
    }

    /** Until the claim has its answer, the patient can't pay the invoice. */
    @PostMapping("/invoices/{id}/claims")
    public ClaimResponse submit(@PathVariable UUID id, @Valid @RequestBody SubmitClaimRequest request) {
        return claims.submit(id, request);
    }

    /** An accepted claim lowers what the patient has to pay. If nothing is left, the invoice is paid. */
    @PostMapping("/claims/{id}/answer")
    public ClaimResponse answer(@PathVariable UUID id, @Valid @RequestBody AnswerClaimRequest request) {
        return claims.answer(id, request);
    }

    /** The claim as a FHIR R4 resource, which other systems can read. */
    @GetMapping(value = "/claims/{id}/fhir", produces = FHIR_JSON)
    @ApiResponse(responseCode = "200", content = @Content(mediaType = FHIR_JSON))
    public ResponseEntity<String> asFhir(@PathVariable UUID id) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(FHIR_JSON))
                .body(claims.asFhirJson(id));
    }
}
