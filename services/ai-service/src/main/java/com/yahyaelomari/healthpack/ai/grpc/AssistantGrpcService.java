package com.yahyaelomari.healthpack.ai.grpc;

import com.yahyaelomari.healthpack.ai.config.AiProperties;
import com.yahyaelomari.healthpack.ai.domain.Answer;
import com.yahyaelomari.healthpack.ai.domain.Citation;
import com.yahyaelomari.healthpack.ai.domain.Question;
import com.yahyaelomari.healthpack.ai.domain.Turn;
import com.yahyaelomari.healthpack.ai.domain.Turn.Speaker;
import com.yahyaelomari.healthpack.ai.exception.ConsentNeededException;
import com.yahyaelomari.healthpack.ai.exception.LimitReachedException;
import com.yahyaelomari.healthpack.ai.exception.NoAnswerException;
import com.yahyaelomari.healthpack.ai.exception.UnavailableException;
import com.yahyaelomari.healthpack.ai.exception.UnusableTextException;
import com.yahyaelomari.healthpack.ai.service.Assistant;
import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.common.grpc.RequestedIds;
import com.yahyaelomari.healthpack.proto.ai.AiAssistantServiceGrpc;
import com.yahyaelomari.healthpack.proto.ai.AskEvent;
import com.yahyaelomari.healthpack.proto.ai.AskRequest;
import com.yahyaelomari.healthpack.proto.ai.End;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import io.micrometer.context.ContextSnapshotFactory;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.grpc.server.service.GrpcService;

/**
 * Answers questions for chat-service and passes each part of the text on at once, as ai.proto describes. Only a HealthPack
 * service gets in: ServiceTokenServerAutoConfiguration in healthpack-common refuses every call without a service token.
 */
@Slf4j
@GrpcService
@RequiredArgsConstructor
public class AssistantGrpcService extends AiAssistantServiceGrpc.AiAssistantServiceImplBase {

    /** Both as agreed in ai.proto. */
    private static final int LONGEST_QUESTION = 2000;

    private static final int LONGEST_HISTORY = 10;

    private final Assistant assistant;
    private final AiProperties properties;

    @Override
    public void ask(AskRequest request, StreamObserver<AskEvent> observer) {
        Question question;
        try {
            question = read(request);
        } catch (StatusRuntimeException e) {
            observer.onError(e);
            return;
        }
        // Each question has a virtual thread of its own. Interrupting one closes the connection it waits for, to Claude
        // or anything else, and that is how an answer is cancelled
        String correlationId = CorrelationId.acceptOrCreate(CorrelationId.current());
        Thread answering = Thread.ofVirtual()
                .name("question-" + question.id())
                .unstarted(ContextSnapshotFactory.builder().build().captureAll().wrap(() -> {
                    try (MDC.MDCCloseable _ = CorrelationId.open(correlationId)) {
                        answer(question, observer);
                    }
                }));
        // chat-service doesn't wait any longer. It still does when the patient closes the chat, and saves the answer
        ((ServerCallStreamObserver<AskEvent>) observer).setOnCancelHandler(answering::interrupt);
        answering.start();
        Thread.startVirtualThread(() -> stopInTime(answering, properties.longestAnswer()));
    }

    private static void stopInTime(Thread answering, Duration longest) {
        try {
            if (!answering.join(longest)) {
                answering.interrupt();
            }
        } catch (InterruptedException _) {
            // Nobody does that. If somebody did, the answer would only have more time
            Thread.currentThread().interrupt();
        }
    }

    private void answer(Question question, StreamObserver<AskEvent> observer) {
        try {
            Answer answer = assistant.ask(
                    question,
                    text -> observer.onNext(AskEvent.newBuilder().setText(text).build()));
            observer.onNext(AskEvent.newBuilder().setEnd(endOf(answer)).build());
            observer.onCompleted();
        } catch (RuntimeException e) {
            observer.onError(statusOf(e, question).asRuntimeException());
        }
    }

    private static Status statusOf(RuntimeException problem, Question question) {
        return switch (problem) {
            case ConsentNeededException e -> Status.PERMISSION_DENIED.withDescription(e.getMessage());
            case LimitReachedException e -> Status.RESOURCE_EXHAUSTED.withDescription(e.getMessage());
            case UnavailableException e -> unavailable(e, question);
            case NoAnswerException e -> unavailable(e, question);
            case UnusableTextException e -> unavailable(e, question);
            default -> {
                // Not its text, which can quote the question or the answer
                log.error(
                        "Question {} failed: {}",
                        question.id(),
                        problem.getClass().getName());
                yield Status.INTERNAL;
            }
        };
    }

    private static Status unavailable(RuntimeException problem, Question question) {
        log.warn("Question {} gets no answer: {}", question.id(), problem.getMessage());
        return Status.UNAVAILABLE.withDescription("There is no answer now");
    }

    private static Question read(AskRequest request) {
        UUID patientId = RequestedIds.read(List.of(request.getPatientId()), 1).getFirst();
        UUID questionId = RequestedIds.read(List.of(request.getQuestionId()), 1).getFirst();
        String text = request.getQuestion().strip();
        if (text.isEmpty() || text.length() > LONGEST_QUESTION) {
            throw Status.INVALID_ARGUMENT
                    .withDescription("A question has 1 to " + LONGEST_QUESTION + " characters")
                    .asRuntimeException();
        }
        List<Turn> before = request.getHistoryList().stream()
                .filter(turn -> !turn.getText().isBlank())
                .map(turn -> new Turn(speakerOf(turn), turn.getText()))
                .toList();
        // The last ones, because they are the closest to the question
        return new Question(
                questionId,
                patientId,
                text,
                before.subList(Math.max(0, before.size() - LONGEST_HISTORY), before.size()));
    }

    private static Speaker speakerOf(com.yahyaelomari.healthpack.proto.ai.Turn turn) {
        return switch (turn.getSpeaker()) {
            case PATIENT -> Speaker.PATIENT;
            case ASSISTANT -> Speaker.ASSISTANT;
            default ->
                throw Status.INVALID_ARGUMENT
                        .withDescription("Nobody knows who said a part of the history")
                        .asRuntimeException();
        };
    }

    private static End endOf(Answer answer) {
        End.Builder end = End.newBuilder();
        for (Citation citation : answer.citations()) {
            end.addCitations(com.yahyaelomari.healthpack.proto.ai.Citation.newBuilder()
                    .setDocumentId(citation.documentId().toString())
                    .setPage(citation.page())
                    .setQuote(citation.quote()));
        }
        return end.build();
    }
}
