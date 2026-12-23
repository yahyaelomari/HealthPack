package com.yahyaelomari.healthpack.chat.live;

import java.util.UUID;

/**
 * Tells one connection that something it sent didn't work, with the status and the text that the REST API would give.
 *
 * @param destination where the frame was sent to, or null
 * @param clientId of the message that wasn't sent, or null
 */
public record ErrorFrame(int status, String detail, String destination, UUID clientId) {}
