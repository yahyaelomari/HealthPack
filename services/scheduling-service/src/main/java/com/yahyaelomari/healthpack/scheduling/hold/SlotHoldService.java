package com.yahyaelomari.healthpack.scheduling.hold;

import com.yahyaelomari.healthpack.scheduling.api.dto.HoldSlotRequest;
import com.yahyaelomari.healthpack.scheduling.api.dto.SlotHoldResponse;
import com.yahyaelomari.healthpack.scheduling.domain.Slot;
import com.yahyaelomari.healthpack.scheduling.exception.SlotHeldException;
import com.yahyaelomari.healthpack.scheduling.exception.SlotNotOfferedException;
import com.yahyaelomari.healthpack.scheduling.exception.SlotUnavailableException;
import com.yahyaelomari.healthpack.scheduling.service.AvailabilityService;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Holds a slot while its form is being filled in. No transaction: nothing here is written to the database. */
@Service
@RequiredArgsConstructor
public class SlotHoldService {

    private final AvailabilityService availabilityService;
    private final SlotHolds slotHolds;
    private final Clock clinicClock;

    public SlotHoldResponse hold(HoldSlotRequest request, String login) {
        Slot slot = new Slot(request.slotStart(), request.slotEnd());
        if (!availabilityService.isOffered(request.practitionerId(), slot)) {
            throw new SlotNotOfferedException();
        }
        if (availabilityService.isBooked(request.practitionerId(), slot)) {
            throw new SlotUnavailableException();
        }
        Duration left = slotHolds.hold(request.practitionerId(), slot, login).orElseThrow(SlotHeldException::new);
        return new SlotHoldResponse(
                request.practitionerId(),
                slot.start(),
                slot.end(),
                clinicClock.instant().plus(left));
    }

    /** The slots that nobody else is holding. */
    public List<Slot> openTo(String login, UUID practitionerId, List<Slot> slots) {
        Set<Slot> held = slotHolds.heldByOthers(practitionerId, slots, login);
        return slots.stream().filter(slot -> !held.contains(slot)).toList();
    }

    public void release(HoldSlotRequest request, String login) {
        slotHolds.release(request.practitionerId(), new Slot(request.slotStart(), request.slotEnd()), login);
    }
}
