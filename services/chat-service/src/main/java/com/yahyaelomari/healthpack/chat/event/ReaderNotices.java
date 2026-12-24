package com.yahyaelomari.healthpack.chat.event;

import com.yahyaelomari.healthpack.chat.domain.ChatMessage;
import com.yahyaelomari.healthpack.chat.domain.ChatRoom;
import com.yahyaelomari.healthpack.chat.domain.Side;
import com.yahyaelomari.healthpack.chat.repository.ChatMessageRepository;
import com.yahyaelomari.healthpack.common.outbox.Outbox;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Has somebody told that a message waits for them, for example by email. The command goes through the outbox, so call
 * this in the transaction that saves the message, after the save.
 */
@Component
@RequiredArgsConstructor
public class ReaderNotices {

    static final String QUEUE = "notify.send";

    private static final Duration USEFUL_FOR = Duration.ofDays(1);

    private final Outbox outbox;
    private final ChatMessageRepository messages;

    /** @param message the reader isn't connected, so they don't see it now */
    public void waiting(ChatRoom room, ChatMessage message) {
        Side reader = room.readerOf(message.getSender());
        // Named after the first unread one, all messages until they read have the same key, and notification-service
        // takes a key once. So a person gets one notice and not ten
        UUID firstUnread = messages.findFirstByRoomIdAndSenderNotAndSentAtAfterOrderBySentAt(
                        room.getId(), reader, room.readUntil(reader))
                .orElse(message)
                .getId();
        outbox.add(
                QUEUE,
                "chat-message",
                new SendNotification(
                        "chat-message:" + room.getId() + ":" + firstUnread,
                        reader,
                        reader == Side.PATIENT ? room.getPatientId() : room.getPractitionerId(),
                        "CHAT_MESSAGE",
                        "ROUTINE",
                        Map.of(),
                        message.getSentAt().plus(USEFUL_FOR)));
    }
}
