package com.yahyaelomari.healthpack.chat.api.dto;

import com.yahyaelomari.healthpack.chat.domain.Citation;
import com.yahyaelomari.healthpack.chat.domain.Side;
import jakarta.annotation.Nullable;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param clientId by which the sender's app recognises its own message. Null for the assistant
 * @param read whether the one it was written to has read it
 * @param citations what an answer of the assistant rests on. Empty for everyone else, and when the documents say nothing
 */
public record MessageResponse(
        UUID id,
        Side sender,
        Instant sentAt,
        @Nullable UUID clientId,
        boolean read,
        String body,
        List<Citation> citations) {

    public MessageResponse {
        citations = citations == null ? List.of() : List.copyOf(citations);
    }
}
