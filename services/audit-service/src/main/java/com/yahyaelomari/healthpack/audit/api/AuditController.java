package com.yahyaelomari.healthpack.audit.api;

import com.yahyaelomari.healthpack.audit.api.dto.AuditCriteria;
import com.yahyaelomari.healthpack.audit.api.dto.AuditEntryResponse;
import com.yahyaelomari.healthpack.audit.api.dto.VerificationResponse;
import com.yahyaelomari.healthpack.audit.service.AuditQueries;
import com.yahyaelomari.healthpack.audit.service.ChainVerifier;
import com.yahyaelomari.healthpack.common.security.PatientAccess;
import com.yahyaelomari.healthpack.common.security.Roles;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditQueries log;
    private final ChainVerifier verifier;
    private final PatientAccess patientAccess;

    @GetMapping("/entries")
    public Page<AuditEntryResponse> search(
            @ParameterObject AuditCriteria criteria,
            @ParameterObject @PageableDefault(size = 20, sort = "position", direction = Sort.Direction.DESC)
                    Pageable pageable) {
        return log.search(criteria, pageable);
    }

    /** What the last check found. */
    @GetMapping("/verification")
    public VerificationResponse lastVerification() {
        return VerificationResponse.of(verifier.last());
    }

    /** Checks the whole log now, instead of waiting for tonight. */
    @PostMapping("/verification")
    public VerificationResponse verify() {
        return VerificationResponse.of(verifier.verify());
    }

    /** Written straight into the answer, so the size of the file doesn't matter. */
    @GetMapping(path = "/patients/{patientId}/export", produces = "text/csv")
    @ApiResponse(responseCode = "200", content = @Content(mediaType = "text/csv", schema = @Schema(type = "string")))
    public void export(@PathVariable UUID patientId, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        patientAccess.check(patientId, Roles.ADMIN);
        response.setContentType("text/csv");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader(
                HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment()
                        .filename("healthpack-history.csv")
                        .build()
                        .toString());
        log.export(
                patientId,
                new AuditQueries.Reader(request.getUserPrincipal().getName(), request.isUserInRole(Roles.ADMIN)),
                response.getWriter());
    }
}
