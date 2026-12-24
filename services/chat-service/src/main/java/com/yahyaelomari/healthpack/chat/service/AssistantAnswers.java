package com.yahyaelomari.healthpack.chat.service;

import com.yahyaelomari.healthpack.chat.api.dto.MessageResponse;
import com.yahyaelomari.healthpack.chat.domain.ChatMessage;
import com.yahyaelomari.healthpack.chat.domain.ChatRoom;
import com.yahyaelomari.healthpack.chat.domain.Citation;
import com.yahyaelomari.healthpack.chat.domain.FailureReason;
import com.yahyaelomari.healthpack.chat.domain.Side;
import com.yahyaelomari.healthpack.chat.exception.NoAnswerException;
import com.yahyaelomari.healthpack.chat.exception.RoomNotFoundException;
import com.yahyaelomari.healthpack.chat.grpc.AssistantClient;
import com.yahyaelomari.healthpack.chat.live.LiveFrames;
import com.yahyaelomari.healthpack.chat.mapper.ChatMapper;
import com.yahyaelomari.healthpack.chat.repository.ChatMessageRepository;
import com.yahyaelomari.healthpack.chat.repository.ChatRoomRepository;
import com.yahyaelomari.healthpack.common.correlation.CorrelationId;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionOperations;

/**
 * The assistant's side of its room. It answers in the background, one question at a time: the room remembers which one,
 * and until when. A copy of this service that dies with a question leaves only that note behind, and it runs out.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AssistantAnswers {

    /** As agreed in ai.proto. */
    private static final int LONGEST_HISTORY = 10;

    /** To save the answer, after the time that ai-service has for it. */
    private static final Duration MARGIN = Duration.ofSeconds(30);

    private final ChatRoomRepository rooms;
    private final ChatMessageRepository messages;
    private final MessageLog messageLog;
    private final AssistantClient assistant;
    private final ChatMapper mapper;
    private final LiveFrames live;
    private final TransactionOperations transaction;
    private final Clock clock;
    private final AsyncTaskExecutor applicationTaskExecutor;

    /** @param room held by this transaction */
    void requireIdle(ChatRoom room) {
        if (room.isAnswering(clock.instant())) {
            throw new StatusConflictException("The assistant is still answering your last question");
        }
    }

    /** Call it in the transaction that saves the question. */
    void reserve(ChatRoom room, ChatMessage question) {
        room.startAnswer(
                question.getId(),
                clock.instant().plus(assistant.longestAnswer()).plus(MARGIN));
    }

    /** Returns at once. Everybody in the room sees the answer grow, and at the end gets it as a message. */
    void answer(UUID roomId, UUID patientId, UUID questionId) {
        String correlationId = CorrelationId.acceptOrCreate(CorrelationId.current());
        applicationTaskExecutor.execute(() -> {
            try (MDC.MDCCloseable _ = CorrelationId.open(correlationId)) {
                write(roomId, patientId, questionId);
            }
        });
    }

    private void write(UUID roomId, UUID patientId, UUID questionId) {
        FailureReason problem;
        try {
            ChatMessage question = messages.findById(questionId).orElseThrow();
            StringBuilder text = new StringBuilder();
            AtomicInteger part = new AtomicInteger();
            List<Citation> citations = assistant.ask(patientId, question, before(question), piece -> {
                text.append(piece);
                live.answer(roomId, questionId, part.getAndIncrement(), piece);
            });
            save(roomId, questionId, text.toString(), citations);
            return;
        } catch (NoAnswerException e) {
            problem = e.getReason();
        } catch (RuntimeException e) {
            // Not its text, which can quote the answer
            log.error(
                    "The answer to question {} could not be saved: {}",
                    questionId,
                    e.getClass().getSimpleName());
            problem = FailureReason.UNAVAILABLE;
        }
        fail(roomId, questionId, problem);
    }

    /** What was said before the question, the oldest first. */
    private List<ChatMessage> before(ChatMessage question) {
        return messages.findByRoomIdAndSentAtBeforeOrderBySentAtDesc(
                        question.getRoomId(), question.getSentAt(), Limit.of(LONGEST_HISTORY))
                .reversed();
    }

    private void save(UUID roomId, UUID questionId, String text, List<Citation> citations) {
        boolean patientAway = messageLog.isReaderAway(rooms.findById(roomId).orElseThrow(), Side.ASSISTANT);
        Optional<MessageResponse> answer = transaction.execute(status -> {
            ChatRoom room = hold(roomId);
            if (!room.endAnswer(questionId)) {
                return Optional.empty();
            }
            return Optional.of(
                    mapper.toResponse(messageLog.add(room, Side.ASSISTANT, text, null, citations, patientAway), false));
        });
        answer.ifPresent(message -> live.message(roomId, message));
    }

    private void fail(UUID roomId, UUID questionId, FailureReason reason) {
        transaction.executeWithoutResult(status -> hold(roomId).endAnswer(questionId));
        live.answerFailed(roomId, questionId, reason);
    }

    private ChatRoom hold(UUID roomId) {
        return rooms.findAndHoldById(roomId).orElseThrow(() -> new RoomNotFoundException(roomId));
    }
}
