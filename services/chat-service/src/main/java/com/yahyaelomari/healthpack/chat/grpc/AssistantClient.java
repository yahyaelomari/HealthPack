package com.yahyaelomari.healthpack.chat.grpc;

import com.yahyaelomari.healthpack.chat.domain.ChatMessage;
import com.yahyaelomari.healthpack.chat.domain.Citation;
import com.yahyaelomari.healthpack.chat.domain.FailureReason;
import com.yahyaelomari.healthpack.chat.domain.Side;
import com.yahyaelomari.healthpack.chat.exception.NoAnswerException;
import com.yahyaelomari.healthpack.proto.ai.AiAssistantServiceGrpc;
import com.yahyaelomari.healthpack.proto.ai.AskEvent;
import com.yahyaelomari.healthpack.proto.ai.AskRequest;
import com.yahyaelomari.healthpack.proto.ai.End;
import com.yahyaelomari.healthpack.proto.ai.Turn;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import java.time.Duration;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.grpc.client.GrpcChannelFactory;
import org.springframework.stereotype.Component;

/** Asks ai-service, which answers from the patient's own documents. */
@Slf4j
@Component
public class AssistantClient {

    private final AiAssistantServiceGrpc.AiAssistantServiceBlockingStub stub;
    private final Duration deadline;

    public AssistantClient(GrpcChannelFactory channels, @Value("${healthpack.grpc.ai.deadline}") Duration deadline) {
        this.stub = AiAssistantServiceGrpc.newBlockingStub(channels.createChannel("ai"));
        this.deadline = deadline;
    }

    /** After this an answer that isn't complete counts as broken off. */
    public Duration longestAnswer() {
        return deadline;
    }

    /**
     * Waits for the whole answer.
     *
     * @param earlier what was said before, the oldest first
     * @param listener gets each piece of the text as soon as it is there
     * @return the citations, once the answer is complete
     * @throws NoAnswerException when it was refused or broke off. What the listener got so far must not be kept
     */
    public List<Citation> ask(
            UUID patientId, ChatMessage question, List<ChatMessage> earlier, Consumer<String> listener) {
        AskRequest request = AskRequest.newBuilder()
                .setPatientId(patientId.toString())
                .setQuestion(question.getBody())
                .setQuestionId(question.getId().toString())
                .addAllHistory(earlier.stream().map(AssistantClient::turn).toList())
                .build();
        try {
            Iterator<AskEvent> events = stub.withDeadlineAfter(deadline.toMillis(), TimeUnit.MILLISECONDS)
                    .ask(request);
            while (events.hasNext()) {
                AskEvent event = events.next();
                if (event.hasEnd()) {
                    return citationsIn(event.getEnd());
                }
                listener.accept(event.getText());
            }
        } catch (StatusRuntimeException e) {
            throw new NoAnswerException(reasonOf(e.getStatus()), e);
        }
        throw new NoAnswerException(FailureReason.UNAVAILABLE, new IllegalStateException("The answer has no end"));
    }

    private static FailureReason reasonOf(Status status) {
        return switch (status.getCode()) {
            case PERMISSION_DENIED -> FailureReason.CONSENT_NEEDED;
            case RESOURCE_EXHAUSTED -> FailureReason.LIMIT_REACHED;
            default -> {
                log.warn("ai-service gave no answer: {}", status.getCode());
                yield FailureReason.UNAVAILABLE;
            }
        };
    }

    private static Turn turn(ChatMessage message) {
        return Turn.newBuilder()
                .setSpeaker(message.getSender() == Side.ASSISTANT ? Turn.Speaker.ASSISTANT : Turn.Speaker.PATIENT)
                .setText(message.getBody())
                .build();
    }

    private static List<Citation> citationsIn(End end) {
        return end.getCitationsList().stream()
                .map(citation -> new Citation(
                        UUID.fromString(citation.getDocumentId()), citation.getPage(), citation.getQuote()))
                .toList();
    }
}
