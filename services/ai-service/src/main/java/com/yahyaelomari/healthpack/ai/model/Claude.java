package com.yahyaelomari.healthpack.ai.model;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.RequestOptions;
import com.anthropic.core.Timeout;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.helpers.MessageAccumulator;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.CitationCharLocation;
import com.anthropic.models.messages.CitationsConfigParam;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.DocumentBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.RawMessageStreamEvent;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlock;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.models.messages.Usage;
import com.yahyaelomari.healthpack.ai.config.AiProperties;
import com.yahyaelomari.healthpack.ai.domain.Answer;
import com.yahyaelomari.healthpack.ai.domain.Citation;
import com.yahyaelomari.healthpack.ai.domain.Piece;
import com.yahyaelomari.healthpack.ai.domain.Turn;
import com.yahyaelomari.healthpack.ai.domain.Turn.Speaker;
import com.yahyaelomari.healthpack.ai.exception.NoAnswerException;
import com.yahyaelomari.healthpack.ai.exception.UnavailableException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.springframework.ai.anthropic.AnthropicSetup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Asks Claude, with Anthropic's own library. Spring AI brings that library, but its chat model isn't used here: it sends
 * the documents again with every earlier question, and then the numbers of the citations don't fit any more (ADR 17).
 *
 * <p>No exception from here holds what Claude said or what was sent: an error can quote it, and both the log and the
 * traces would keep it.
 */
@Component
public class Claude {

    /** While Claude thinks, the stream still shows a sign of life every few seconds. */
    private static final Duration LONGEST_SILENCE = Duration.ofSeconds(60);

    private static final Duration LONGEST_WAY = Duration.ofSeconds(5);

    /** Only for a request that got no answer at all. An answer that broke off isn't asked for again. */
    private static final int RETRIES = 2;

    private final AnthropicClient client;
    private final AiProperties.Claude settings;
    private final RequestOptions options;
    private final MeterRegistry metrics;

    /**
     * The same for every patient and every question, so that Claude keeps it and reads it again for a tenth of the price.
     * One changed letter would mean starting again, so nothing is ever filled in.
     */
    private final TextBlockParam instructions;

    public Claude(
            AiProperties properties,
            @Value("classpath:prompts/assistant.md") Resource instructions,
            ObservationRegistry observations,
            MeterRegistry metrics)
            throws IOException {
        this.settings = properties.claude();
        this.metrics = metrics;
        this.instructions = TextBlockParam.builder()
                .text(instructions.getContentAsString(StandardCharsets.UTF_8))
                .cacheControl(CacheControlEphemeral.builder().build())
                .build();
        this.options = RequestOptions.builder()
                .timeout(Timeout.builder()
                        .connect(LONGEST_WAY)
                        .read(LONGEST_SILENCE)
                        .request(properties.longestAnswer())
                        .build())
                .build();
        this.client = AnthropicSetup.setupSyncClient(
                settings.baseUrl(),
                settings.apiKey(),
                properties.longestAnswer(),
                RETRIES,
                null,
                Map.of(),
                observations,
                null);
    }

    @PreDestroy
    void close() {
        client.close();
    }

    /**
     * Waits for the whole answer. To cancel it, interrupt the thread.
     *
     * @param pieces what the answer may rest on, at least one
     * @param before what was said before, oldest first
     * @param listener gets each part of the text as soon as it is there
     * @throws NoAnswerException when Claude refused or didn't finish. What the listener got so far must not be kept
     * @throws UnavailableException when Claude can't be reached, or the connection broke off
     */
    public Answer answer(List<Piece> pieces, List<Turn> before, String question, Consumer<String> listener) {
        Message message = read(requestFor(pieces, before, question), listener);
        count(message.usage());
        // The reason may be missing or a new one. Only this one says that Claude had nothing more to say
        if (!message.stopReason().equals(Optional.of(StopReason.END_TURN))) {
            throw new NoAnswerException("Claude stopped early: "
                    + message.stopReason().map(StopReason::toString).orElse("no reason"));
        }
        return answerIn(message, pieces);
    }

    private Message read(MessageCreateParams request, Consumer<String> listener) {
        MessageAccumulator whole = MessageAccumulator.create();
        boolean complete = false;
        try (StreamResponse<RawMessageStreamEvent> stream = client.messages().createStreaming(request, options)) {
            Iterator<RawMessageStreamEvent> events = stream.stream().iterator();
            while (events.hasNext()) {
                RawMessageStreamEvent event = whole.accumulate(events.next());
                complete = event.isMessageStop();
                event.contentBlockDelta()
                        .flatMap(delta -> delta.delta().text())
                        .ifPresent(delta -> listener.accept(delta.text()));
            }
        } catch (AnthropicServiceException e) {
            throw new UnavailableException("Claude answers " + e.statusCode());
        } catch (AnthropicException | UncheckedIOException e) {
            throw new UnavailableException(
                    "Claude can't be reached: " + e.getClass().getSimpleName());
        }
        if (!complete) {
            throw new UnavailableException("Claude's answer broke off");
        }
        return whole.message();
    }

    /**
     * No temperature and nothing about thinking: this model refuses both. How much it thinks is what the effort says.
     */
    private MessageCreateParams requestFor(List<Piece> pieces, List<Turn> before, String question) {
        MessageCreateParams.Builder request = MessageCreateParams.builder()
                .model(settings.model())
                .maxTokens(settings.maxTokens())
                .outputConfig(OutputConfig.builder()
                        .effort(OutputConfig.Effort.of(settings.effort()))
                        .build())
                .systemOfTextBlockParams(List.of(instructions));
        before.stream()
                // A conversation begins with the patient
                .dropWhile(turn -> turn.speaker() == Speaker.ASSISTANT)
                .forEach(turn -> {
                    if (turn.speaker() == Speaker.PATIENT) {
                        request.addUserMessage(turn.text());
                    } else {
                        request.addAssistantMessage(turn.text());
                    }
                });
        List<ContentBlockParam> content = new ArrayList<>();
        for (Piece piece : pieces) {
            content.add(ContentBlockParam.ofDocument(DocumentBlockParam.builder()
                    .textSource(piece.text())
                    // Only a number. The real ID means nothing to Claude, so it doesn't get it
                    .title(String.valueOf(content.size() + 1))
                    // For all of them or for none, that is a rule of the API
                    .citations(CitationsConfigParam.builder().enabled(true).build())
                    .build()));
        }
        content.add(
                ContentBlockParam.ofText(TextBlockParam.builder().text(question).build()));
        return request.addUserMessageOfBlockParams(content).build();
    }

    private static Answer answerIn(Message message, List<Piece> pieces) {
        List<TextBlock> texts = message.content().stream()
                .flatMap(block -> block.text().stream())
                .toList();
        String text = texts.stream().map(TextBlock::text).collect(Collectors.joining());
        if (text.isBlank()) {
            throw new NoAnswerException("Claude's answer is empty");
        }
        List<Citation> citations = texts.stream()
                .flatMap(block -> block.citations().stream())
                .flatMap(List::stream)
                .flatMap(citation -> citation.charLocation().stream())
                .map(citation -> citationOf(citation, pieces))
                .distinct()
                .toList();
        Usage usage = message.usage();
        return new Answer(
                text,
                citations,
                message.model().asString(),
                Math.toIntExact(usage.inputTokens()),
                Math.toIntExact(usage.cacheReadInputTokens().orElse(0L)),
                Math.toIntExact(usage.outputTokens()));
    }

    private static Citation citationOf(CitationCharLocation citation, List<Piece> pieces) {
        long number = citation.documentIndex();
        if (number < 0 || number >= pieces.size()) {
            throw new NoAnswerException("Claude cites a document that it didn't get");
        }
        Piece piece = pieces.get((int) number);
        return new Citation(
                piece.documentId(), piece.page(), citation.citedText().strip());
    }

    /** An answer that can't be used has its price too. */
    private void count(Usage usage) {
        metrics.counter("healthpack.ai.tokens", "kind", "input").increment(usage.inputTokens());
        metrics.counter("healthpack.ai.tokens", "kind", "cache-read")
                .increment(usage.cacheReadInputTokens().orElse(0L));
        metrics.counter("healthpack.ai.tokens", "kind", "cache-write")
                .increment(usage.cacheCreationInputTokens().orElse(0L));
        metrics.counter("healthpack.ai.tokens", "kind", "output").increment(usage.outputTokens());
    }
}
