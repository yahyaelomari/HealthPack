package com.yahyaelomari.healthpack.scheduling.event;

import java.util.Map;
import java.util.UUID;

/**
 * The command that document-service takes from the queue {@code pdf.render}. It has its own copy of this
 * record; what both must match is the example in healthpack-proto, {@code messages/pdf-render.json}.
 */
public record RenderPdf(String idempotencyKey, String type, UUID patientId, Map<String, String> content) {}
