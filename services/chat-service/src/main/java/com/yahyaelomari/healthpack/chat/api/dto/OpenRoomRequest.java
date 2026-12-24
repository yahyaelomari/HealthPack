package com.yahyaelomari.healthpack.chat.api.dto;

import java.util.UUID;

/**
 * Exactly one of the three. The other side of the room is always the caller, so nobody can open a room for two others.
 *
 * @param patientId whom a practitioner wants to write to
 * @param practitionerId whom a patient wants to write to
 * @param assistant true when a patient wants to ask the AI assistant
 */
public record OpenRoomRequest(UUID patientId, UUID practitionerId, Boolean assistant) {}
