package com.yahyaelomari.healthpack.ai.service;

import com.yahyaelomari.healthpack.ai.domain.Piece;
import com.yahyaelomari.healthpack.ai.repository.DocumentPieces;
import com.yahyaelomari.healthpack.ai.repository.PatientLock;
import com.yahyaelomari.healthpack.ai.repository.QuestionLog;
import com.yahyaelomari.healthpack.ai.repository.ReadAgainList;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the assistant knows about patients. Each change is one transaction, so nobody ever sees half of it. */
@Service
@RequiredArgsConstructor
public class AssistantMemory {

    private final PatientLock lock;
    private final DocumentPieces pieces;
    private final QuestionLog questions;
    private final ReadAgainList readAgain;

    @Transactional(readOnly = true)
    public boolean knows(UUID documentId) {
        return pieces.hasDocument(documentId);
    }

    /**
     * Saves a document, instead of what was there of it.
     *
     * @param vectors one for each piece, in the same order
     */
    @Transactional
    public void replace(UUID patientId, UUID documentId, List<Piece> document, List<float[]> vectors) {
        // Two listeners can read the same document at the same time
        lock.hold(patientId);
        pieces.deleteDocument(documentId);
        pieces.add(patientId, document, vectors);
    }

    /** Forgets the patient's documents, and everything they asked. */
    @Transactional
    public void erase(UUID patientId) {
        lock.hold(patientId);
        pieces.deleteAllOf(patientId);
        questions.deleteAllOf(patientId);
    }

    /**
     * The same after a withdrawal, which can be an old one. If the patient has allowed it again since, their documents
     * have to be read once more, and {@link ReadAgainJob} finds that out.
     */
    @Transactional
    public void eraseAndReadAgain(UUID patientId) {
        erase(patientId);
        readAgain.add(patientId);
    }
}
