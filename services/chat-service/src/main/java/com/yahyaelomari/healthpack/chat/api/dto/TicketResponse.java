package com.yahyaelomari.healthpack.chat.api.dto;

import java.time.Instant;

/** @param ticket for {@code /ws/chat?ticket=...}, and good for one connection */
public record TicketResponse(String ticket, Instant expiresAt) {}
