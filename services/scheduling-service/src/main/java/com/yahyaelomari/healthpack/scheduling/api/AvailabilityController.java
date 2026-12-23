package com.yahyaelomari.healthpack.scheduling.api;

import com.yahyaelomari.healthpack.scheduling.api.dto.FreeSlotsResponse;
import com.yahyaelomari.healthpack.scheduling.api.dto.SetAvailabilityRequest;
import com.yahyaelomari.healthpack.scheduling.api.dto.WorkingHours;
import com.yahyaelomari.healthpack.scheduling.domain.Slot;
import com.yahyaelomari.healthpack.scheduling.hold.SlotHoldService;
import com.yahyaelomari.healthpack.scheduling.service.AvailabilityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** A practitioner's working week, and the slots in it that can still be booked. */
@RestController
@RequestMapping("/api/v1/practitioners/{practitionerId}")
@RequiredArgsConstructor
public class AvailabilityController {

    private final AvailabilityService availabilityService;
    private final SlotHoldService slotHoldService;

    @PutMapping("/availability")
    public List<WorkingHours> replaceHours(
            @PathVariable UUID practitionerId, @Valid @RequestBody SetAvailabilityRequest request) {
        return availabilityService.replaceHours(practitionerId, request);
    }

    @GetMapping("/availability")
    public List<WorkingHours> findHours(@PathVariable UUID practitionerId) {
        return availabilityService.findHours(practitionerId);
    }

    /** Only times, never who booked the others. The month at most is what keeps this list short. */
    @GetMapping("/slots")
    public FreeSlotsResponse findFreeSlots(
            @PathVariable UUID practitionerId,
            @RequestParam LocalDate from,
            @RequestParam(defaultValue = "7") @Min(1) @Max(31) int days,
            Principal caller) {
        List<Slot> free = availabilityService.findFreeSlots(practitionerId, from, days);
        return new FreeSlotsResponse(
                availabilityService.timeZone().getId(), slotHoldService.openTo(caller.getName(), practitionerId, free));
    }
}
