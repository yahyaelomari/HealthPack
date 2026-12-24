package com.yahyaelomari.healthpack.common.grpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RequestedIdsTest {

    private static final String FIRST = "bbbbbbbb-0000-4000-8000-000000000000";
    private static final String SECOND = "aaaaaaaa-0000-4000-8000-000000000000";

    @Test
    void eachIdIsReadOnceInTheOrderOfTheRequest() {
        assertThat(RequestedIds.read(List.of(FIRST, SECOND, FIRST.toUpperCase()), 3))
                .containsExactly(UUID.fromString(FIRST), UUID.fromString(SECOND));
    }

    @Test
    void noIdsAreFine() {
        assertThat(RequestedIds.read(List.of(), 3)).isEmpty();
    }

    @Test
    void tooManyAreRefusedEvenWhenTheyRepeat() {
        assertRefused(List.of(FIRST, FIRST, FIRST), 2);
    }

    @Test
    void anythingElseThanAnIdIsRefused() {
        assertRefused(List.of(FIRST, "42"), 2);
        assertRefused(List.of(""), 2);
    }

    private static void assertRefused(List<String> ids, int most) {
        assertThatThrownBy(() -> RequestedIds.read(ids, most))
                .isInstanceOfSatisfying(
                        StatusRuntimeException.class,
                        ex -> assertThat(ex.getStatus().getCode()).isEqualTo(Status.Code.INVALID_ARGUMENT));
    }
}
