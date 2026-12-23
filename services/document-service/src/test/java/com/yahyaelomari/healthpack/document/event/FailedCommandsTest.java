package com.yahyaelomari.healthpack.document.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import com.yahyaelomari.healthpack.document.config.RenderProperties;
import com.yahyaelomari.healthpack.document.service.DocumentJobs;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.dao.DataAccessResourceFailureException;
import tools.jackson.databind.json.JsonMapper;

/** What RenderPdfListenerTest can't show with a RabbitMQ and a database that work. */
class FailedCommandsTest {

    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final DocumentJobs jobs = mock(DocumentJobs.class);
    private final FailedCommands failures =
            new FailedCommands(rabbit, new RenderProperties(List.of(Duration.ofMinutes(1))), jobs, new JsonMapper());
    private final Message command = MessageBuilder.withBody(
                    "{\"idempotencyKey\":\"confirmation:1\"}".getBytes(StandardCharsets.UTF_8))
            .build();

    @Test
    void aCommandWaitsForItsNextTryEvenWhenTheDatabaseIsDown() {
        rabbitAnswers(true, null);
        doThrow(new DataAccessResourceFailureException("down")).when(jobs).tryFailed(any());

        assertThatCode(() -> failures.recover(command, new IllegalStateException()))
                .doesNotThrowAnyException();

        assertThat(command.getMessageProperties().<Integer>getHeader(FailedCommands.FAILURES))
                .isEqualTo(1);
    }

    @ParameterizedTest(name = "taken: {0}")
    @ValueSource(booleans = {true, false})
    void aCommandStaysInItsQueueUnlessRabbitHasReallyTakenTheCopy(boolean taken) {
        // Taken but returned: there is no such waiting queue
        rabbitAnswers(taken, taken ? new ReturnedMessage(command, 312, "NO_ROUTE", "", "") : null);
        IllegalStateException problem = new IllegalStateException();

        assertThatThrownBy(() -> failures.recover(command, problem)).isInstanceOf(ImmediateRequeueAmqpException.class);
    }

    private void rabbitAnswers(boolean taken, ReturnedMessage returned) {
        doAnswer(call -> {
                    CorrelationData receipt = call.getArgument(3);
                    receipt.setReturned(returned);
                    receipt.getFuture().complete(new CorrelationData.Confirm(taken, null));
                    return null;
                })
                .when(rabbit)
                .send(eq(""), eq("pdf.render.wait-60000ms"), any(Message.class), any(CorrelationData.class));
    }
}
