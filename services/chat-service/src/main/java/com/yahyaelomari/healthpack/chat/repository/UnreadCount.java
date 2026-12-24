package com.yahyaelomari.healthpack.chat.repository;

import java.util.UUID;

/** How many messages of a room somebody has not read. */
public record UnreadCount(UUID roomId, long messages) {}
