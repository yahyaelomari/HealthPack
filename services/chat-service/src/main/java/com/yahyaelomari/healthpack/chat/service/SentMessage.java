package com.yahyaelomari.healthpack.chat.service;

import com.yahyaelomari.healthpack.chat.api.dto.MessageResponse;

/** @param isNew false when the same message was sent before */
public record SentMessage(MessageResponse message, boolean isNew) {}
