package com.yahyaelomari.healthpack.chat.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.yahyaelomari.healthpack.chat.domain.Side;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.SimpMessageSendingOperations;

@ExtendWith(OutputCaptureExtension.class)
class LiveFramesTest {

    /** The change is saved by then, so whoever made it must not get an error. */
    @Test
    void withoutRabbitNothingIsSentAndNothingFails(CapturedOutput log) {
        SimpMessageSendingOperations broker = mock();
        doThrow(new MessageDeliveryException("my knee hurts"))
                .when(broker)
                .convertAndSend(anyString(), any(Object.class));

        assertThatNoException().isThrownBy(() -> new LiveFrames(broker).typing(UUID.randomUUID(), Side.PATIENT));

        assertThat(log).contains("RabbitMQ is not answering").doesNotContain("my knee hurts");
    }
}
