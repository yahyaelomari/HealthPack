package com.yahyaelomari.healthpack.chat.api.dto;

import java.util.List;

/**
 * A part of the history, the newest message first.
 *
 * @param more whether there are older ones. Ask for them with {@code before} and the ID of the last one here
 */
public record HistoryResponse(List<MessageResponse> messages, boolean more) {}
