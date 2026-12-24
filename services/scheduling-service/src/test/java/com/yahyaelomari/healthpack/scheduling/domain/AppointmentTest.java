package com.yahyaelomari.healthpack.scheduling.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Requested, confirmed, completed, with a way out to cancelled until it has taken place. */
class AppointmentTest {

    private static final Instant NINE = Instant.parse("2099-01-05T09:00:00Z");

    private static final Consumer<Appointment> CONFIRM = Appointment::confirm;
    private static final Consumer<Appointment> COMPLETE = Appointment::complete;
    private static final Consumer<Appointment> CANCEL = appointment -> appointment.cancel("no longer needed");
    private static final Consumer<Appointment> MOVE =
            appointment -> appointment.reschedule(NINE.plusSeconds(3600), NINE.plusSeconds(5400));

    @Test
    void anAppointmentGoesFromRequestedToCompleted() {
        Appointment appointment = requested();
        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.REQUESTED);

        appointment.confirm();
        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);

        appointment.complete();
        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.COMPLETED);
    }

    static Stream<Arguments> changesThatComeTooLate() {
        Appointment completed = requested();
        completed.confirm();
        completed.complete();
        Appointment cancelled = requested();
        cancelled.cancel("no longer needed");
        return Stream.of(
                Arguments.of("complete before it is confirmed", requested(), COMPLETE),
                Arguments.of("confirm a completed one", completed, CONFIRM),
                Arguments.of("cancel a completed one", completed, CANCEL),
                Arguments.of("move a completed one", completed, MOVE),
                Arguments.of("confirm a cancelled one", cancelled, CONFIRM),
                Arguments.of("complete a cancelled one", cancelled, COMPLETE),
                Arguments.of("cancel a cancelled one", cancelled, CANCEL),
                Arguments.of("move a cancelled one", cancelled, MOVE));
    }

    @Test
    void cancellingKeepsWhatThePatientCameFor() {
        Appointment appointment = requested();

        appointment.cancel("no longer needed");

        assertThat(appointment.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(appointment.getReason()).isEqualTo("check-up");
        assertThat(appointment.getCancelReason()).isEqualTo("no longer needed");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("changesThatComeTooLate")
    void aChangeTheStatusDoesNotAllowIsRefusedAndLeavesItAsItWas(
            String what, Appointment appointment, Consumer<Appointment> change) {
        AppointmentStatus before = appointment.getStatus();

        assertThatThrownBy(() -> change.accept(appointment)).isInstanceOf(StatusConflictException.class);

        assertThat(appointment.getStatus()).isEqualTo(before);
        assertThat(appointment.getSlotStart()).isEqualTo(NINE);
    }

    private static Appointment requested() {
        return Appointment.builder()
                .practitionerId(UUID.randomUUID())
                .patientId(UUID.randomUUID())
                .slotStart(NINE)
                .slotEnd(NINE.plusSeconds(1800))
                .reason("check-up")
                .build();
    }
}
