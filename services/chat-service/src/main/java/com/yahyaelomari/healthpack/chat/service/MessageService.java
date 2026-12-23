package com.yahyaelomari.healthpack.chat.service;

import com.yahyaelomari.healthpack.chat.api.dto.HistoryResponse;
import com.yahyaelomari.healthpack.chat.api.dto.MessageResponse;
import com.yahyaelomari.healthpack.chat.api.dto.SendMessageRequest;
import com.yahyaelomari.healthpack.chat.domain.Caller;
import com.yahyaelomari.healthpack.chat.domain.ChatMessage;
import com.yahyaelomari.healthpack.chat.domain.ChatRoom;
import com.yahyaelomari.healthpack.chat.domain.RoomStatus;
import com.yahyaelomari.healthpack.chat.domain.RoomType;
import com.yahyaelomari.healthpack.chat.domain.Side;
import com.yahyaelomari.healthpack.chat.exception.MessageNotFoundException;
import com.yahyaelomari.healthpack.chat.exception.QuestionTooLongException;
import com.yahyaelomari.healthpack.chat.exception.RoomNotFoundException;
import com.yahyaelomari.healthpack.chat.exception.TooManyMessagesException;
import com.yahyaelomari.healthpack.chat.live.LiveFrames;
import com.yahyaelomari.healthpack.chat.live.SendingLimit;
import com.yahyaelomari.healthpack.chat.mapper.ChatMapper;
import com.yahyaelomari.healthpack.chat.repository.ChatMessageRepository;
import com.yahyaelomari.healthpack.chat.repository.ChatRoomRepository;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

/**
 * What is written in a room, the same way for REST and for a live connection. A message is saved first and sent live
 * after the commit, so nobody ever sees one that isn't in the history.
 */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@RequiredArgsConstructor
public class MessageService {

    /** As agreed in ai.proto. */
    static final int LONGEST_QUESTION = 2000;

    private final ChatRoomRepository rooms;
    private final ChatMessageRepository messages;
    private final MessageLog messageLog;
    private final AssistantAnswers assistant;
    private final ChatMapper mapper;
    private final LiveFrames live;
    private final SendingLimit limit;
    private final TransactionOperations transaction;

    public SentMessage send(Caller caller, UUID roomId, SendMessageRequest request) {
        ChatRoom room = getOrThrow(roomId);
        Side sender = sideOrThrow(caller, room);
        if (room.getType() == RoomType.ASSISTANT && request.body().length() > LONGEST_QUESTION) {
            throw new QuestionTooLongException(LONGEST_QUESTION);
        }
        if (!limit.allowsMessage(caller.login())) {
            throw new TooManyMessagesException();
        }
        boolean readerAway = messageLog.isReaderAway(room, sender);
        SentMessage sent = transaction.execute(status -> save(roomId, sender, request, readerAway));
        // Also when it was sent before: its sender may still wait for this frame
        live.message(roomId, sent.message());
        if (sent.isNew() && room.getType() == RoomType.ASSISTANT) {
            assistant.answer(roomId, room.getPatientId(), sent.message().id());
        }
        return sent;
    }

    private SentMessage save(UUID roomId, Side sender, SendMessageRequest request, boolean readerAway) {
        // From here on the messages of this room wait for each other, so looking for the same one is enough
        ChatRoom room = rooms.findAndHoldById(roomId).orElseThrow(() -> new RoomNotFoundException(roomId));
        Optional<ChatMessage> before = messages.findByRoomIdAndClientId(roomId, request.clientId());
        if (before.isPresent()) {
            if (before.get().getSender() != sender) {
                throw new StatusConflictException("This clientId belongs to another message");
            }
            return new SentMessage(describe(room, before.get()), false);
        }
        if (room.getType() == RoomType.ASSISTANT) {
            assistant.requireIdle(room);
        }
        ChatMessage message = messageLog.add(room, sender, request.body(), request.clientId(), null, readerAway);
        if (room.getType() == RoomType.ASSISTANT) {
            assistant.reserve(room, message);
        }
        return new SentMessage(describe(room, message), true);
    }

    /** @param before the ID of a message, to get the ones that are older, or null for the newest */
    public HistoryResponse history(Caller caller, UUID roomId, UUID before, int size) {
        ChatRoom room = getOrThrow(roomId);
        sideOrThrow(caller, room);
        Limit oneMore = Limit.of(size + 1); // which only shows that there is more
        List<ChatMessage> found = before == null
                ? messages.findByRoomIdOrderBySentAtDesc(roomId, oneMore)
                : messages.findByRoomIdAndSentAtBeforeOrderBySentAtDesc(roomId, timeOf(before, roomId), oneMore);
        return new HistoryResponse(
                found.stream()
                        .limit(size)
                        .map(message -> describe(room, message))
                        .toList(),
                found.size() > size);
    }

    /** The caller has seen everything up to this message. */
    public void read(Caller caller, UUID roomId, UUID messageId) {
        Side reader = sideOrThrow(caller, getOrThrow(roomId));
        Instant until = timeOf(messageId, roomId);
        boolean isNews = transaction.execute(status -> rooms.findAndHoldById(roomId)
                .orElseThrow(() -> new RoomNotFoundException(roomId))
                .markRead(reader, until));
        if (isNews) {
            live.read(roomId, reader, messageId);
        }
    }

    /** Nobody keeps this. Too much of it is dropped without a word, because nobody misses it. */
    public void typing(Caller caller, UUID roomId) {
        ChatRoom room = getOrThrow(roomId);
        Side who = sideOrThrow(caller, room);
        if (room.getStatus() == RoomStatus.OPEN && limit.allowsTyping(caller.login())) {
            live.typing(roomId, who);
        }
    }

    private MessageResponse describe(ChatRoom room, ChatMessage message) {
        return mapper.toResponse(message, room.isRead(message.getSender(), message.getSentAt()));
    }

    private Instant timeOf(UUID messageId, UUID roomId) {
        return messages.findByIdAndRoomId(messageId, roomId)
                .orElseThrow(() -> new MessageNotFoundException(messageId))
                .getSentAt();
    }

    private ChatRoom getOrThrow(UUID roomId) {
        return rooms.findById(roomId).orElseThrow(() -> new RoomNotFoundException(roomId));
    }

    private static Side sideOrThrow(Caller caller, ChatRoom room) {
        return caller.sideIn(room).orElseThrow(() -> new RoomNotFoundException(room.getId()));
    }
}
