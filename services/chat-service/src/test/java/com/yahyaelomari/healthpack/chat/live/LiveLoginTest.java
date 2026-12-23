package com.yahyaelomari.healthpack.chat.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.chat.domain.Caller;
import java.security.Principal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LiveLoginTest {

    @Test
    void aConnectionBelongsToWhoeverGotItsTicket() {
        Caller caller = new Caller("pat", UUID.randomUUID(), null);

        assertThat(LiveLogin.callerOf(LiveLogin.of(caller))).isEqualTo(caller);
        assertThat(LiveLogin.of(caller).getName()).isEqualTo("pat");
    }

    @Test
    void withoutATicketItBelongsToNobody() {
        Principal somebody = () -> "pat";

        assertThatThrownBy(() -> LiveLogin.callerOf(null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> LiveLogin.callerOf(somebody)).isInstanceOf(IllegalStateException.class);
    }
}
