package com.yahyaelomari.healthpack.common.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.CommonLoggingErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.MessageListenerContainer;

@ExtendWith(OutputCaptureExtension.class)
class KafkaListenerAutoConfigurationTest {

    /** Spring's own handler skips a message after ten. */
    private static final int TRIES = 12;

    private final ApplicationContextRunner service = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(KafkaListenerAutoConfiguration.class));

    @Test
    void aMessageThatFailsIsReadAgainHoweverOftenItFailed(CapturedOutput log) {
        ConsumerRecord<?, ?> message = new ConsumerRecord<>("healthpack.patients", 2, 7L, "key", "what it says");
        Consumer<?, ?> consumer = mock(Consumer.class);
        MessageListenerContainer container = mock(MessageListenerContainer.class);
        Exception failure = new IllegalStateException("the database is restarting");

        service.run(context -> {
            DefaultErrorHandler handler = context.getBean(DefaultErrorHandler.class);
            for (int i = 0; i < TRIES; i++) {
                // Returning without an exception would mean that it is done with this message
                assertThatThrownBy(() -> handler.handleRemaining(failure, List.of(message), consumer, container))
                        .hasMessageContaining("not yet recovered");
            }
        });

        verify(consumer, times(TRIES)).seek(new TopicPartition("healthpack.patients", 2), 7L);
        assertThat(log)
                .contains("Message 7 in partition 2 of healthpack.patients could not be handled, attempt 12")
                .contains("the database is restarting")
                .doesNotContain("what it says");
    }

    @Test
    void aServiceCanDecideOtherwise() {
        service.withBean(CommonLoggingErrorHandler.class)
                .run(context -> assertThat(context)
                        .getBean(CommonErrorHandler.class)
                        .isInstanceOf(CommonLoggingErrorHandler.class));
    }
}
