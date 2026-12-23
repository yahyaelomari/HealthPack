package com.yahyaelomari.healthpack.chat.api.dto;

import com.yahyaelomari.healthpack.chat.domain.RoomStatus;
import com.yahyaelomari.healthpack.chat.domain.RoomType;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.UUID;

/**
 * @param practitionerId null in the room of the assistant
 * @param lastActivityAt the last message, or when the room was opened
 * @param unread how many messages the caller has not read
 * @param online whether the other person is connected, or null when nobody can say or it is the assistant
 * @param answering whether the assistant is still working on a question
 */
public record RoomResponse(
        UUID id,
        RoomType type,
        UUID patientId,
        @Nullable UUID practitionerId,
        RoomStatus status,
        Instant lastActivityAt,
        long unread,
        @Nullable Boolean online,
        boolean answering) {}
