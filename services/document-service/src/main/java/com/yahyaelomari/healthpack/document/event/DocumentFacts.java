package com.yahyaelomari.healthpack.document.event;

import com.yahyaelomari.healthpack.common.outbox.EventOutbox;
import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.StoredDocument;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tells every service that wants to know that there is a new document. Call it in the transaction that saves it.
 * {@code events/documents.json} in healthpack-proto shows what a reader gets.
 */
@Component
@RequiredArgsConstructor
public class DocumentFacts {

    static final String TOPIC = "healthpack.documents";

    private final EventOutbox outbox;

    public void stored(StoredDocument document) {
        outbox.add(TOPIC, "document.stored", document.getId(), new Data(document.getPatientId(), document.getType()));
    }

    /** Neither the name of the file nor what is in it. Whoever needs that asks for it with the ID. */
    private record Data(UUID patientId, DocumentType documentType) {}
}
