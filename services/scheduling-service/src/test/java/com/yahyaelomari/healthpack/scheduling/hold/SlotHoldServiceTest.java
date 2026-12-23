package com.yahyaelomari.healthpack.scheduling.hold;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.scheduling.api.dto.HoldSlotRequest;
import com.yahyaelomari.healthpack.scheduling.domain.Slot;
import com.yahyaelomari.healthpack.scheduling.exception.SlotHeldException;
import com.yahyaelomari.healthpack.scheduling.exception.SlotNotOfferedException;
import com.yahyaelomari.healthpack.scheduling.exception.SlotUnavailableException;
import com.yahyaelomari.healthpack.scheduling.service.AvailabilityService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SlotHoldServiceTest {

    private static final Instant NOW = Instant.parse("2099-01-05T08:00:00Z");
    private static final UUID PRACTITIONER = UUID.randomUUID();
    private static final Slot TEN =
            new Slot(Instant.parse("2099-01-05T10:00:00Z"), Instant.parse("2099-01-05T10:30:00Z"));
    private static final Slot ELEVEN =
            new Slot(Instant.parse("2099-01-05T11:00:00Z"), Instant.parse("2099-01-05T11:30:00Z"));
    private static final HoldSlotRequest REQUEST = new HoldSlotRequest(PRACTITIONER, TEN.start(), TEN.end());

    @Mock
    private AvailabilityService availabilityService;

    @Mock
    private SlotHolds slotHolds;

    private SlotHoldService service;

    @BeforeEach
    void setUp() {
        service = new SlotHoldService(availabilityService, slotHolds, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void aFreeSlotIsHeldAndTheCallerKnowsUntilWhen() {
        when(availabilityService.isOffered(PRACTITIONER, TEN)).thenReturn(true);
        when(slotHolds.hold(PRACTITIONER, TEN, "me")).thenReturn(Optional.of(Duration.ofMinutes(2)));

        assertThat(service.hold(REQUEST, "me").expiresAt()).isEqualTo("2099-01-05T08:02:00Z");
    }

    @Test
    void aSlotSomeoneElseHoldsIsRefused() {
        when(availabilityService.isOffered(PRACTITIONER, TEN)).thenReturn(true);
        when(slotHolds.hold(PRACTITIONER, TEN, "me")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.hold(REQUEST, "me")).isInstanceOf(SlotHeldException.class);
    }

    @Test
    void aTimeThatIsNoSlotOrIsBookedIsNeverHeld() {
        assertThatThrownBy(() -> service.hold(REQUEST, "me")).isInstanceOf(SlotNotOfferedException.class);

        when(availabilityService.isOffered(PRACTITIONER, TEN)).thenReturn(true);
        when(availabilityService.isBooked(PRACTITIONER, TEN)).thenReturn(true);
        assertThatThrownBy(() -> service.hold(REQUEST, "me")).isInstanceOf(SlotUnavailableException.class);

        verifyNoInteractions(slotHolds);
    }

    @Test
    void aSearchLeavesOutWhatOthersHold() {
        when(slotHolds.heldByOthers(PRACTITIONER, List.of(TEN, ELEVEN), "me")).thenReturn(Set.of(TEN));

        assertThat(service.openTo("me", PRACTITIONER, List.of(TEN, ELEVEN))).containsExactly(ELEVEN);
    }
}
