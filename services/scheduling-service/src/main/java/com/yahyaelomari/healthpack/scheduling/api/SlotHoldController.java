package com.yahyaelomari.healthpack.scheduling.api;

import com.yahyaelomari.healthpack.scheduling.api.dto.HoldSlotRequest;
import com.yahyaelomari.healthpack.scheduling.api.dto.SlotHoldResponse;
import com.yahyaelomari.healthpack.scheduling.hold.SlotHoldService;
import jakarta.validation.Valid;
import java.security.Principal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Called when a slot is picked, and again when the form is closed without booking. */
@RestController
@RequestMapping("/api/v1/slots")
@RequiredArgsConstructor
public class SlotHoldController {

    private final SlotHoldService slotHoldService;

    @PostMapping("/hold")
    public SlotHoldResponse hold(@Valid @RequestBody HoldSlotRequest request, Principal caller) {
        return slotHoldService.hold(request, caller.getName());
    }

    @PostMapping("/release")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@Valid @RequestBody HoldSlotRequest request, Principal caller) {
        slotHoldService.release(request, caller.getName());
    }
}
