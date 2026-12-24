package com.yahyaelomari.healthpack.chat.live;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.chat.api.dto.MessageResponse;
import com.yahyaelomari.healthpack.chat.domain.FailureReason;
import com.yahyaelomari.healthpack.chat.domain.Side;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.json.JsonMapper;

class RoomFrameTest {

    private static final UUID ROOM = UUID.fromString("16161616-0000-4000-8000-000000000001");
    private static final UUID MESSAGE = UUID.fromString("16161616-0000-4000-8000-000000000101");

    /** How much of a frame Spring writes to the log when the connection to RabbitMQ breaks. */
    private static final int LOGGED = 80;

    private static final String TEXT = "my knee hurts";

    private final JsonMapper json = new JsonMapper();

    static Stream<RoomFrame> withText() {
        return Stream.of(
                RoomFrame.message(
                        ROOM,
                        new MessageResponse(
                                MESSAGE, Side.PATIENT, Instant.EPOCH, UUID.randomUUID(), false, TEXT, List.of())),
                RoomFrame.answer(ROOM, MESSAGE, 0, TEXT));
    }

    @ParameterizedTest
    @MethodSource("withText")
    void whatPeopleWriteIsNotInThePartThatCanBeLogged(RoomFrame frame) {
        String sent = json.writeValueAsString(frame);

        assertThat(sent.indexOf(TEXT)).isGreaterThan(LOGGED);
    }

    @Test
    void aFrameHasOnlyTheFieldsOfItsKind() {
        assertThat(json.writeValueAsString(RoomFrame.answerFailed(ROOM, MESSAGE, FailureReason.CONSENT_NEEDED)))
                .isEqualTo("""
                        {"kind":"answer-failed","roomId":"16161616-0000-4000-8000-000000000001",\
                        "messageId":"16161616-0000-4000-8000-000000000101","reason":"consent-needed"}""");
        assertThat(json.writeValueAsString(RoomFrame.typing(ROOM, Side.PATIENT)))
                .isEqualTo("""
                        {"kind":"typing","roomId":"16161616-0000-4000-8000-000000000001","side":"PATIENT"}""");
    }
}
