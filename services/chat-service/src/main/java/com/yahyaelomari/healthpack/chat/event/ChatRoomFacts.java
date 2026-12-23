package com.yahyaelomari.healthpack.chat.event;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.yahyaelomari.healthpack.chat.domain.ChatMessage;
import com.yahyaelomari.healthpack.chat.domain.ChatRoom;
import com.yahyaelomari.healthpack.chat.domain.Side;
import com.yahyaelomari.healthpack.common.outbox.EventOutbox;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Tells every service that wants to know what happened in a chat room. Call it in the transaction that saves the
 * change. {@code events/chat-rooms.json} in healthpack-proto shows what a reader gets.
 */
@Component
@RequiredArgsConstructor
public class ChatRoomFacts {

    static final String TOPIC = "healthpack.chat-rooms";

    private final EventOutbox outbox;

    /** For the first time, or again after it was closed. */
    public void opened(ChatRoom room) {
        publish("chat-room.opened", room, null, null);
    }

    public void sent(ChatRoom room, ChatMessage message) {
        publish("chat-message.sent", room, message.getId(), message.getSender());
    }

    public void closed(ChatRoom room) {
        publish("chat-room.closed", room, null, null);
    }

    private void publish(String type, ChatRoom room, UUID messageId, Side sender) {
        outbox.add(
                TOPIC, type, room.getId(), new Data(room.getPatientId(), room.getPractitionerId(), messageId, sender));
    }

    /**
     * Never what was written.
     *
     * @param practitionerId left out for the room of the assistant
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record Data(UUID patientId, UUID practitionerId, UUID messageId, Side sender) {}
}
