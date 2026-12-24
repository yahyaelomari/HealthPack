package com.yahyaelomari.healthpack.document.service;

import com.yahyaelomari.healthpack.document.domain.DocumentContent;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import com.yahyaelomari.healthpack.document.grpc.PractitionerClient;
import com.yahyaelomari.healthpack.document.repository.DocumentJobRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** Who is named in a document besides the patient, for whoever must take names out of its text. */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentNames {

    private final DocumentJobRepository jobs;
    private final DocumentContents contents;
    private final PractitionerClient practitioners;

    /**
     * @return empty when nobody else is named, or nobody knows any more who it was
     * @throws com.yahyaelomari.healthpack.document.exception.SchedulingServiceUnavailableException when nobody can say
     *     right now. An empty list instead would let the name through
     */
    public List<String> in(StoredDocument document) {
        DocumentContent content = contents.of(jobs.findById(document.getJobId()).orElseThrow());
        if (content.practitioner() != null) {
            return List.of(content.practitioner());
        }
        UUID practitionerId = content.practitionerId();
        if (practitionerId == null) {
            return List.of();
        }
        Optional<String> name = practitioners.nameOf(practitionerId);
        if (name.isEmpty()) {
            log.error("Practitioner {} of document {} is unknown", practitionerId, document.getId());
        }
        return name.stream().toList();
    }
}
