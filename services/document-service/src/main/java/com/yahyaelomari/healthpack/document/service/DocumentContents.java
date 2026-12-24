package com.yahyaelomari.healthpack.document.service;

import com.yahyaelomari.healthpack.document.domain.DocumentContent;
import com.yahyaelomari.healthpack.document.domain.DocumentJob;
import com.yahyaelomari.healthpack.document.exception.ImpossibleDocumentException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Reads what the sender of a command wrote into it. */
@Component
@RequiredArgsConstructor
public class DocumentContents {

    private final JsonMapper json;

    /** @throws ImpossibleDocumentException when something is missing that this type of document needs */
    public DocumentContent of(DocumentJob job) {
        try {
            return json.convertValue(job.getContent(), job.getType().getContentType());
        } catch (JacksonException e) {
            // Without the cause, because it can quote the content
            throw new ImpossibleDocumentException("Job " + job.getId() + " lacks something its document needs");
        }
    }
}
