package com.yahyaelomari.healthpack.document.api.dto;

import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import java.time.Instant;
import java.util.UUID;

public record DocumentResponse(
        UUID id, DocumentType type, int pageCount, long sizeBytes, boolean signed, Instant createdAt) {

    public static DocumentResponse of(StoredDocument document) {
        return new DocumentResponse(
                document.getId(),
                document.getType(),
                document.getPageCount(),
                document.getSizeBytes(),
                document.isSigned(),
                document.getCreatedAt());
    }
}
