package com.yahyaelomari.healthpack.chat.live;

import com.yahyaelomari.healthpack.chat.api.dto.MessageResponse;
import com.yahyaelomari.healthpack.chat.domain.FailureReason;
import com.yahyaelomari.healthpack.chat.domain.Side;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessageSendingOperations;
import org.springframework.stereotype.Component;

/**
 * Sends frames to whoever is connected, to whichever copy of this service: RabbitMQ passes them on. Nobody is told
 * twice and nothing is kept, so call it after the change is saved. Whoever misses a frame finds the message in the
 * history.
 */
@Slf4j
@Component
public class LiveFrames {

    static final String ROOM = "/topic/rooms.";

    private final SimpMessageSendingOperations broker;

    /** @param broker needs the WebSocket configuration, which needs this one */
    public LiveFrames(@Lazy SimpMessageSendingOperations broker) {
        this.broker = broker;
    }

    public void message(UUID roomId, MessageResponse message) {
        send(ROOM + roomId, RoomFrame.message(roomId, message));
    }

    public void read(UUID roomId, Side reader, UUID messageId) {
        send(ROOM + roomId, RoomFrame.read(roomId, reader, messageId));
    }

    public void typing(UUID roomId, Side who) {
        send(ROOM + roomId, RoomFrame.typing(roomId, who));
    }

    public void presence(UUID roomId, Side who, boolean online) {
        send(ROOM + roomId, RoomFrame.presence(roomId, who, online));
    }

    public void answer(UUID roomId, UUID question, int part, String text) {
        send(ROOM + roomId, RoomFrame.answer(roomId, question, part, text));
    }

    public void answerFailed(UUID roomId, UUID question, FailureReason reason) {
        send(ROOM + roomId, RoomFrame.answerFailed(roomId, question, reason));
    }

    public void alert(UUID practitionerId, AlertFrame alert) {
        send(alertsOf(practitionerId), alert);
    }

    public void error(String connection, ErrorFrame error) {
        send(errorsOf(connection), error);
    }

    /** Only the server knows these two names. {@link FrameRules} lets nobody subscribe to them directly. */
    static String alertsOf(UUID practitionerId) {
        return "/topic/practitioners." + practitionerId + ".alerts";
    }

    static String errorsOf(String connection) {
        return "/topic/connections." + connection + ".errors";
    }

    private void send(String destination, Object frame) {
        try {
            broker.convertAndSend(destination, frame);
        } catch (MessagingException e) {
            // Not its text, which can quote the frame
            log.warn(
                    "RabbitMQ is not answering, so a frame was not sent live: {}",
                    e.getClass().getSimpleName());
        }
    }
}
