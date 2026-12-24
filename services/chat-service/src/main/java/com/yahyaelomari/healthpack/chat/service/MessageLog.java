package com.yahyaelomari.healthpack.chat.service;

import com.yahyaelomari.healthpack.chat.domain.ChatMessage;
import com.yahyaelomari.healthpack.chat.domain.ChatRoom;
import com.yahyaelomari.healthpack.chat.domain.Citation;
import com.yahyaelomari.healthpack.chat.domain.Side;
import com.yahyaelomari.healthpack.chat.event.ChatRoomFacts;
import com.yahyaelomari.healthpack.chat.event.ReaderNotices;
import com.yahyaelomari.healthpack.chat.live.Presence;
import com.yahyaelomari.healthpack.chat.repository.ChatMessageRepository;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Adds messages to a room, with everything that has to be saved along with one. */
@Component
@RequiredArgsConstructor
public class MessageLog {

    private final ChatMessageRepository messages;
    private final ChatRoomFacts facts;
    private final ReaderNotices notices;
    private final Presence presence;
    private final Clock clock;

    /**
     * Whether the person who should read it isn't connected. Without an answer from Redis they count as away: a notice
     * too many is better than a message nobody hears about. Ask before the transaction starts.
     */
    public boolean isReaderAway(ChatRoom room, Side sender) {
        Side reader = room.readerOf(sender);
        if (reader == Side.ASSISTANT) {
            return false;
        }
        UUID person = reader == Side.PATIENT ? room.getPatientId() : room.getPractitionerId();
        return !presence.of(List.of(person)).getOrDefault(person, false);
    }

    /** @param room held by this transaction, so its messages get their times one after another */
    @Transactional(propagation = Propagation.MANDATORY)
    public ChatMessage add(
            ChatRoom room, Side sender, String body, UUID clientId, List<Citation> citations, boolean readerAway) {
        ChatMessage message = messages.saveAndFlush(ChatMessage.builder()
                .roomId(room.getId())
                .sender(sender)
                .body(body)
                .clientId(clientId)
                .citations(citations)
                .sentAt(room.addMessage(clock.instant()))
                .build());
        facts.sent(room, message);
        if (readerAway) {
            notices.waiting(room, message);
        }
        return message;
    }
}
