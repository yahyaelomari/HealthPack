package com.yahyaelomari.healthpack.ai.service;

import com.yahyaelomari.healthpack.ai.config.AiProperties;
import com.yahyaelomari.healthpack.ai.domain.Answer;
import com.yahyaelomari.healthpack.ai.domain.Identifiers;
import com.yahyaelomari.healthpack.ai.domain.Piece;
import com.yahyaelomari.healthpack.ai.domain.Question;
import com.yahyaelomari.healthpack.ai.domain.Turn;
import com.yahyaelomari.healthpack.ai.exception.ConsentNeededException;
import com.yahyaelomari.healthpack.ai.exception.LimitReachedException;
import com.yahyaelomari.healthpack.ai.exception.NoAnswerException;
import com.yahyaelomari.healthpack.ai.exception.UnavailableException;
import com.yahyaelomari.healthpack.ai.grpc.ConsentClient;
import com.yahyaelomari.healthpack.ai.grpc.PatientClient;
import com.yahyaelomari.healthpack.ai.model.Claude;
import com.yahyaelomari.healthpack.ai.model.VoyageEmbeddingModel;
import com.yahyaelomari.healthpack.ai.repository.DailyLimit;
import com.yahyaelomari.healthpack.ai.repository.DocumentPieces;
import com.yahyaelomari.healthpack.ai.repository.QuestionLog;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

/**
 * Answers a question from the patient's own documents.
 *
 * <p>The row of the question is written before the consent is checked, and the answer can only be saved to that row. The
 * consent is checked again right before that. When the patient takes it back at any moment after the last check, the fact
 * about it erases the row, with the answer or before it arrives. So nothing is left behind, however the two meet.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Assistant {

    static final String NOTHING_FOUND =
            "I found nothing about this in your documents. Your practitioner can help you with it. "
                    + "If this is an emergency, call the emergency number now.";

    private final AiProperties properties;
    private final ConsentClient consents;
    private final PatientClient patients;
    private final VoyageEmbeddingModel voyage;
    private final Claude claude;
    private final DocumentPieces pieces;
    private final QuestionLog questions;
    private final DailyLimit limit;
    private final MeterRegistry metrics;
    private final Clock clock;

    /**
     * Waits for the whole answer. To cancel it, interrupt the thread.
     *
     * @param listener gets each part of the text as soon as it is there
     * @return the answer, once it is complete and saved
     * @throws ConsentNeededException when the patient doesn't allow it, or took it back in the meantime
     * @throws LimitReachedException when the patient has asked enough for today
     * @throws UnavailableException when something that is needed is down
     * @throws NoAnswerException when Claude gave no complete answer. What the listener got must not be kept
     */
    public Answer ask(Question question, Consumer<String> listener) {
        questions.begin(question, clock.instant());
        try {
            return answer(question, timed(listener));
        } catch (RuntimeException e) {
            forget(question);
            throw e;
        }
    }

    private Answer answer(Question question, Consumer<String> listener) {
        if (!consents.allowsAssistant(question.patientId())) {
            throw new ConsentNeededException(question.patientId());
        }
        if (!properties.hasKeys()) {
            throw new UnavailableException(
                    "ANTHROPIC_API_KEY or VOYAGE_API_KEY is not set, so no question is answered");
        }
        LocalDate today = LocalDate.now(clock.withZone(properties.zone()));
        if (!limit.allows(question.id(), question.patientId(), today, properties.questionsPerDay())) {
            throw new LimitReachedException(question.patientId(), properties.questionsPerDay());
        }
        // Nothing that says who asks leaves this service, in the question as little as in the documents
        Identifiers identifiers = patients.identifiersOf(question.patientId())
                .orElseThrow(() -> new UnavailableException("Patient " + question.patientId() + " is unknown"));
        String text = identifiers.removeFrom(question.text());
        Answer answer = write(question, text, identifiers, listener);
        // Once more, because writing takes a while, and the fact that erases the row can be late
        if (!consents.allowsAssistant(question.patientId())
                || !questions.finish(question, text, answer, clock.instant())) {
            throw new ConsentNeededException(question.patientId());
        }
        return answer;
    }

    private Answer write(Question question, String text, Identifiers identifiers, Consumer<String> listener) {
        List<Piece> found = pieces.findSimilar(
                question.patientId(),
                voyage.embedQuestion(text),
                properties.search().mostPieces(),
                properties.search().leastSimilarity());
        if (found.isEmpty()) {
            listener.accept(NOTHING_FOUND);
            return new Answer(NOTHING_FOUND, List.of(), null, 0, 0, 0);
        }
        List<Turn> before = question.before().stream()
                .map(turn -> new Turn(turn.speaker(), identifiers.removeFrom(turn.text())))
                .toList();
        return claude.answer(found, before, text, listener);
    }

    /** Measures how long a patient waits before something appears. */
    private Consumer<String> timed(Consumer<String> listener) {
        Timer.Sample asked = Timer.start(metrics);
        AtomicBoolean waiting = new AtomicBoolean(true);
        return words -> {
            if (waiting.getAndSet(false)) {
                asked.stop(metrics.timer("healthpack.ai.first-word"));
            }
            listener.accept(words);
        };
    }

    private void forget(Question question) {
        // The caller may have hung up. An interrupted thread can't talk to the database, and this must still happen
        boolean interrupted = Thread.interrupted();
        try {
            questions.forget(question);
        } catch (DataAccessException e) {
            // There are only IDs in it, and the nightly job takes it away
            log.warn(
                    "The empty row of question {} stays: {}",
                    question.id(),
                    e.getClass().getSimpleName());
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
