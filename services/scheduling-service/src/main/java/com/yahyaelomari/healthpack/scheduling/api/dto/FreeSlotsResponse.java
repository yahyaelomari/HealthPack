package com.yahyaelomari.healthpack.scheduling.api.dto;

import com.yahyaelomari.healthpack.scheduling.domain.Slot;
import java.util.List;

/** Slots are in UTC. {@code timeZone} is the clinic's, the one to show them in. */
public record FreeSlotsResponse(String timeZone, List<Slot> slots) {}
