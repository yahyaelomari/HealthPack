package com.yahyaelomari.healthpack.lab.api;

import com.yahyaelomari.healthpack.lab.api.dto.WaitingOrderResponse;
import com.yahyaelomari.healthpack.lab.service.LabOrderService;
import com.yahyaelomari.healthpack.lab.service.LabReportService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** For the computer of a laboratory: what it has to do, and what it found out. */
@RestController
@RequiredArgsConstructor
public class LabReportController {

    private static final String HL7 = "application/hl7-v2";
    private static final int LAST_PAGE = 1_000_000;

    private final LabOrderService labOrders;
    private final LabReportService labReports;

    /**
     * What waits for a result, for the laboratory and for practitioners: STAT before urgent before routine, and the
     * oldest first. No other order is offered.
     */
    @GetMapping("/api/v1/lab-orders/waiting")
    public Page<WaitingOrderResponse> waiting(
            @RequestParam(defaultValue = "0") @Min(0) @Max(LAST_PAGE) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return labOrders.waiting(PageRequest.of(page, size));
    }

    /**
     * Takes an ORU^R01 message with results and answers with an ACK message. MSA-1 in it is AA when everything is in
     * the record, and AE or AR when nothing is; then ERR-8 says why. The same message can be sent again without harm.
     */
    @PostMapping(value = "/api/v1/lab-results/hl7", consumes = HL7, produces = HL7)
    public String receive(@RequestBody @NotBlank @Size(max = 200_000) String message, Principal laboratory) {
        return labReports.receive(laboratory.getName(), message);
    }
}
