package com.yahyaelomari.healthpack.document.api;

import com.yahyaelomari.healthpack.document.api.dto.DocumentResponse;
import com.yahyaelomari.healthpack.document.api.dto.DownloadLink;
import com.yahyaelomari.healthpack.document.api.dto.JobResponse;
import com.yahyaelomari.healthpack.document.domain.JobStatus;
import com.yahyaelomari.healthpack.document.service.DocumentAccess;
import com.yahyaelomari.healthpack.document.service.DocumentQueries;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentQueries documents;
    private final DocumentAccess access;

    /** Only the types that the caller may see: an administrator gets no lab reports, and a pharmacist only prescriptions. */
    @GetMapping
    public Page<DocumentResponse> findByPatient(
            @RequestParam UUID patientId,
            @ParameterObject
                    @PageableDefault(
                            size = 20,
                            sort = {"createdAt", "id"},
                            direction = Sort.Direction.DESC)
                    Pageable pageable) {
        return documents.ofPatient(patientId, access.typesOf(patientId), pageable);
    }

    /** A POST, because every call makes a new link, and nothing on the way may keep the answer. */
    @PostMapping("/{id}/link")
    public DownloadLink link(@PathVariable UUID id) {
        return documents.linkTo(id);
    }

    /** For an administrator who wants to know what is still to be made, and what failed. */
    @GetMapping("/jobs")
    public Page<JobResponse> findJobs(
            @RequestParam(required = false) JobStatus status,
            @ParameterObject
                    @PageableDefault(
                            size = 20,
                            sort = {"createdAt", "id"},
                            direction = Sort.Direction.DESC)
                    Pageable pageable) {
        return documents.jobs(status, pageable);
    }
}
