package com.yahyaelomari.healthpack.document.event;

import com.yahyaelomari.healthpack.document.domain.DocumentType;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * The command to make one document.
 *
 * @param idempotencyKey the same for every copy of one command, so that the document is made once
 * @param patientId whom it is about. Their name is looked up when the document is made
 * @param content what else the document says, with the fields of the type's content record
 */
public record RenderPdf(String idempotencyKey, DocumentType type, UUID patientId, Map<String, Object> content) {

    public RenderPdf {
        Objects.requireNonNull(idempotencyKey, "idempotencyKey is required");
        Objects.requireNonNull(type, "type is required");
        Objects.requireNonNull(patientId, "patientId is required");
        content = Map.copyOf(Objects.requireNonNull(content, "content is required"));
    }
}
