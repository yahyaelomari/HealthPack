package com.yahyaelomari.healthpack.bff.api.dto;

import com.yahyaelomari.healthpack.bff.access.Part;
import com.yahyaelomari.healthpack.bff.access.Viewer;
import com.yahyaelomari.healthpack.bff.exception.NotForYouException;
import jakarta.annotation.Nullable;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * A patient, and what the caller may see of them. That is decided once, when the record is opened, and travels along:
 * the fields load later, on other threads, and none of them has to find out again who is asking.
 *
 * @param deceasedOn null while the patient lives
 * @param closed nothing new may be recorded: they left or died, or the record was a duplicate
 * @param visible nothing, until {@link #seenBy} says otherwise
 */
public record Patient(
        UUID id,
        String mrn,
        String firstName,
        String lastName,
        @Nullable LocalDate birthDate,
        @Nullable LocalDate deceasedOn,
        boolean closed,
        Set<Part> visible) {

    public Patient(
            UUID id,
            String mrn,
            String firstName,
            String lastName,
            @Nullable LocalDate birthDate,
            @Nullable LocalDate deceasedOn,
            boolean closed) {
        this(id, mrn, firstName, lastName, birthDate, deceasedOn, closed, Set.of());
    }

    public Patient seenBy(Viewer viewer) {
        return new Patient(id, mrn, firstName, lastName, birthDate, deceasedOn, closed, viewer.partsOf(id));
    }

    /** @throws NotForYouException when the caller may not see this part */
    public void require(Part part) {
        if (!visible.contains(part)) {
            throw new NotForYouException(part.getLabel());
        }
    }
}
