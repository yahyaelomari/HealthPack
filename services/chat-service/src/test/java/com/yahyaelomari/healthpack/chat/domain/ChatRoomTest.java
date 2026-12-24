package com.yahyaelomari.healthpack.chat.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChatRoomTest {

    private static final Instant NINE = Instant.parse("2026-01-12T09:00:00Z");
    private static final Duration TWO_MINUTES = Duration.ofMinutes(2);

    private final ChatRoom care = ChatRoom.between(UUID.randomUUID(), UUID.randomUUID(), NINE);
    private final ChatRoom assistant = ChatRoom.withAssistant(UUID.randomUUID(), NINE);

    @Test
    void aMessageIsLaterThanTheOneBeforeItWhateverTheClockSays() {
        Instant first = care.addMessage(NINE.plusSeconds(10));
        Instant atTheSameMoment = care.addMessage(NINE.plusSeconds(10));
        Instant fromAServerWhoseClockIsSlow = care.addMessage(NINE.plusSeconds(3));

        assertThat(first).isEqualTo(NINE.plusSeconds(10)).isBefore(atTheSameMoment);
        assertThat(fromAServerWhoseClockIsSlow).isAfter(atTheSameMoment).isEqualTo(care.getLastActivityAt());
    }

    @Test
    void aClosedRoomTakesNoMessagesUntilItIsOpenedAgain() {
        care.close();

        assertThatThrownBy(() -> care.addMessage(NINE)).isInstanceOf(StatusConflictException.class);
        assertThatThrownBy(care::close).isInstanceOf(StatusConflictException.class);

        assertThat(care.reopen()).isTrue();
        assertThat(care.reopen()).isFalse();
        assertThat(care.addMessage(NINE)).isAfter(NINE);
    }

    @Test
    void eachSideReadsForItself() {
        Instant sent = care.addMessage(NINE.plusSeconds(1));
        assertThat(care.isRead(Side.PATIENT, sent)).isFalse();

        assertThat(care.markRead(Side.PRACTITIONER, sent)).isTrue();

        assertThat(care.isRead(Side.PATIENT, sent)).isTrue();
        assertThat(care.isRead(Side.PRACTITIONER, sent)).isFalse();
    }

    @Test
    void whatWasReadStaysRead() {
        Instant first = care.addMessage(NINE.plusSeconds(1));
        Instant second = care.addMessage(NINE.plusSeconds(2));
        care.markRead(Side.PATIENT, second);

        assertThat(care.markRead(Side.PATIENT, first)).isFalse();
        assertThat(care.readUntil(Side.PATIENT)).isEqualTo(second);
    }

    @Test
    void everyMessageHasOneReader() {
        assertThat(care.readerOf(Side.PATIENT)).isEqualTo(Side.PRACTITIONER);
        assertThat(care.readerOf(Side.PRACTITIONER)).isEqualTo(Side.PATIENT);
        assertThat(assistant.readerOf(Side.PATIENT)).isEqualTo(Side.ASSISTANT);
        assertThat(assistant.readerOf(Side.ASSISTANT)).isEqualTo(Side.PATIENT);
        assertThat(assistant.isRead(Side.PATIENT, NINE.plusSeconds(1))).isTrue();
    }

    @Test
    void aQuestionBlocksTheRoomOnlyForAWhile() {
        UUID question = UUID.randomUUID();
        assertThat(assistant.isAnswering(NINE)).isFalse();

        assistant.startAnswer(question, NINE.plus(TWO_MINUTES));

        assertThat(assistant.isAnswering(NINE)).isTrue();
        assertThat(assistant.isAnswering(NINE.plus(TWO_MINUTES))).isFalse();
        assertThat(assistant.endAnswer(question)).isTrue();
        assertThat(assistant.isAnswering(NINE)).isFalse();
    }

    @Test
    void anAnswerThatCameTooLateDoesNotEndTheNextQuestion() {
        UUID givenUp = UUID.randomUUID();
        UUID next = UUID.randomUUID();
        assistant.startAnswer(givenUp, NINE);
        assistant.startAnswer(next, NINE.plus(TWO_MINUTES));

        assertThat(assistant.endAnswer(givenUp)).isFalse();
        assertThat(assistant.isAnswering(NINE)).isTrue();
    }

    @Test
    void whatIsLoggedAboutAMessageLeavesOutItsText() {
        ChatMessage message = ChatMessage.builder()
                .roomId(UUID.randomUUID())
                .sender(Side.PATIENT)
                .body("my knee hurts")
                .build();

        assertThat(message).hasToString("ChatMessage{id=null, sender=PATIENT}");
        assertThat(care).hasToString("ChatRoom{id=null, type=CARE, status=OPEN}");
    }
}
