package com.yahyaelomari.healthpack.ai.service;

import com.yahyaelomari.healthpack.ai.domain.Identifiers;
import com.yahyaelomari.healthpack.ai.domain.Piece;
import com.yahyaelomari.healthpack.ai.exception.UnusableTextException;
import com.yahyaelomari.healthpack.ai.grpc.ConsentClient;
import com.yahyaelomari.healthpack.ai.grpc.DocumentClient;
import com.yahyaelomari.healthpack.ai.grpc.DocumentIds;
import com.yahyaelomari.healthpack.ai.grpc.DocumentText;
import com.yahyaelomari.healthpack.ai.grpc.PatientClient;
import com.yahyaelomari.healthpack.ai.model.VoyageEmbeddingModel;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Reads the documents of the patients who allow it, so that the assistant can find something in them. A patient who
 * doesn't allow it has nothing here, and nothing of theirs goes to Voyage.
 *
 * <p>Whether they allow it is known in identity-service only, so it can change at any moment in between. That is why it
 * is asked again after the pieces are saved:
 *
 * <ul>
 *   <li>Taken back before the second look: this erases what it just saved.
 *   <li>Taken back after it: the fact {@code consent.withdrawn} comes later than the pieces, and erases them.
 * </ul>
 *
 * <p>If this service stops between the two, Kafka or {@link ReadAgainJob} comes back to the patient, and the first look
 * erases them.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentIndex {

    private final ConsentClient consents;
    private final PatientClient patients;
    private final DocumentClient documents;
    private final VoyageEmbeddingModel voyage;
    private final AssistantMemory memory;

    /** Reads one document. Reading it a second time replaces what was there. */
    public void read(UUID patientId, UUID documentId) {
        if (!stillAllowed(patientId)) {
            return;
        }
        Optional<List<Piece>> pieces = piecesOf(patientId, documentId);
        if (pieces.isEmpty()) {
            return;
        }
        List<float[]> vectors;
        try {
            vectors =
                    voyage.embedDocuments(pieces.get().stream().map(Piece::text).toList());
        } catch (UnusableTextException e) {
            // The same text again won't help, and this fact would hold up all the others behind it
            log.error("Document {} can't be searched: {}", documentId, e.getMessage());
            return;
        }
        memory.replace(patientId, documentId, pieces.get(), vectors);
        if (stillAllowed(patientId)) {
            log.info("Document {} can be searched now, in {} pieces", documentId, vectors.size());
        }
    }

    /**
     * Reads all documents of a patient that aren't there yet. It can take a while, and when it fails in between, the
     * next try goes on where this one stopped.
     */
    public void readAll(UUID patientId) {
        if (!stillAllowed(patientId)) {
            return;
        }
        UUID last = null;
        DocumentIds step;
        do {
            step = documents.documentsOf(patientId, last);
            for (UUID documentId : step.ids()) {
                if (!memory.knows(documentId)) {
                    read(patientId, documentId);
                }
                last = documentId;
            }
        } while (step.more() && !step.ids().isEmpty());
    }

    /** Forgets everything about the patient when they don't allow it. */
    private boolean stillAllowed(UUID patientId) {
        if (consents.allowsAssistant(patientId)) {
            return true;
        }
        memory.erase(patientId);
        return false;
    }

    /** @return empty when there is nothing to read */
    private Optional<List<Piece>> piecesOf(UUID patientId, UUID documentId) {
        Optional<DocumentText> document = documents.textOf(documentId);
        if (document.isEmpty() || !document.get().patientId().equals(patientId)) {
            log.warn("Document {} of patient {} can't be read, so it is skipped", documentId, patientId);
            return Optional.empty();
        }
        Optional<Identifiers> identifiers = patients.identifiersOf(patientId);
        if (identifiers.isEmpty()) {
            // Without knowing the name, it can't be taken out
            log.error("Patient {} is unknown, so document {} is skipped", patientId, documentId);
            return Optional.empty();
        }
        Identifiers unwanted = identifiers.get().and(document.get().names());
        List<String> pages = document.get().pages();
        List<Piece> pieces = IntStream.range(0, pages.size())
                .boxed()
                // First the names of the whole page, then the cut. A name that is cut in two would not be found
                .flatMap(page -> PageSplitter.split(unwanted.removeFrom(pages.get(page))).stream()
                        .map(text -> new Piece(documentId, page + 1, text)))
                .toList();
        if (pieces.isEmpty()) {
            log.warn("Document {} has no text", documentId);
            return Optional.empty();
        }
        return Optional.of(pieces);
    }
}
