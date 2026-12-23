package com.yahyaelomari.healthpack.chat.live;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.yahyaelomari.healthpack.chat.api.dto.MessageResponse;
import com.yahyaelomari.healthpack.chat.domain.FailureReason;
import com.yahyaelomari.healthpack.chat.domain.Side;
import java.util.UUID;

/**
 * What everyone in a room gets while they are connected. Fields that a kind doesn't use are left out.
 *
 * <p>The IDs come first for a reason: when the connection to RabbitMQ breaks, Spring logs the first 80 characters of
 * the frame it was sending, and what people write must not end up there.
 *
 * @param side who has read, is typing, came or left
 * @param messageId the last message that was read, or the question that is being answered
 * @param part counts the pieces of an answer from 0, so a missing one is noticed
 * @param text the next piece of an answer. The whole answer follows as a {@code message}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record RoomFrame(
        Kind kind,
        UUID roomId,
        UUID messageId,
        Side side,
        Boolean online,
        FailureReason reason,
        MessageResponse message,
        Integer part,
        String text) {

    public enum Kind {
        @JsonProperty("message")
        MESSAGE,
        @JsonProperty("read")
        READ,
        @JsonProperty("typing")
        TYPING,
        @JsonProperty("presence")
        PRESENCE,
        @JsonProperty("answer")
        ANSWER,
        @JsonProperty("answer-failed")
        ANSWER_FAILED
    }

    static RoomFrame message(UUID roomId, MessageResponse message) {
        return new RoomFrame(Kind.MESSAGE, roomId, null, null, null, null, message, null, null);
    }

    static RoomFrame read(UUID roomId, Side reader, UUID messageId) {
        return new RoomFrame(Kind.READ, roomId, messageId, reader, null, null, null, null, null);
    }

    static RoomFrame typing(UUID roomId, Side who) {
        return new RoomFrame(Kind.TYPING, roomId, null, who, null, null, null, null, null);
    }

    static RoomFrame presence(UUID roomId, Side who, boolean online) {
        return new RoomFrame(Kind.PRESENCE, roomId, null, who, online, null, null, null, null);
    }

    static RoomFrame answer(UUID roomId, UUID question, int part, String text) {
        return new RoomFrame(Kind.ANSWER, roomId, question, null, null, null, null, part, text);
    }

    static RoomFrame answerFailed(UUID roomId, UUID question, FailureReason reason) {
        return new RoomFrame(Kind.ANSWER_FAILED, roomId, question, null, null, reason, null, null, null);
    }
}
