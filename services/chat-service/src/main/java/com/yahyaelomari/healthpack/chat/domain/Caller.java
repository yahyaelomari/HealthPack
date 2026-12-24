package com.yahyaelomari.healthpack.chat.domain;

import com.yahyaelomari.healthpack.chat.exception.NoRecordException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Who is asking: a login, and the records it stands for. A practitioner can be a patient of the clinic as well.
 *
 * @param login the subject of the token
 * @param patientId null when the login isn't a patient's
 * @param practitionerId null when it isn't a practitioner's
 */
public record Caller(String login, UUID patientId, UUID practitionerId) {

    /** Empty for a room of other people. */
    public Optional<Side> sideIn(ChatRoom room) {
        if (room.getPatientId().equals(patientId)) {
            return Optional.of(Side.PATIENT);
        }
        if (practitionerId != null && practitionerId.equals(room.getPractitionerId())) {
            return Optional.of(Side.PRACTITIONER);
        }
        return Optional.empty();
    }

    /** One ID for each record. */
    public List<UUID> records() {
        return Stream.of(patientId, practitionerId).filter(id -> id != null).toList();
    }

    public UUID requirePatientId() {
        if (patientId == null) {
            throw NoRecordException.ofPatient();
        }
        return patientId;
    }

    public UUID requirePractitionerId() {
        if (practitionerId == null) {
            throw NoRecordException.ofPractitioner();
        }
        return practitionerId;
    }

    /** For somebody who can't be in any room. */
    public void requireAnyRecord() {
        if (records().isEmpty()) {
            throw NoRecordException.ofAnyone();
        }
    }
}
