package com.yahyaelomari.healthpack.ai.evals;

import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.ai.AiServiceApplication;
import com.yahyaelomari.healthpack.ai.domain.Answer;
import com.yahyaelomari.healthpack.ai.domain.Question;
import com.yahyaelomari.healthpack.ai.domain.Turn;
import com.yahyaelomari.healthpack.ai.service.Assistant;
import com.yahyaelomari.healthpack.ai.service.DocumentIndex;
import com.yahyaelomari.healthpack.ai.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.ai.support.FakeClaude;
import com.yahyaelomari.healthpack.ai.support.OtherServices;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * Answers the questions of evals/assistant with the real code of this service. It is no test, and its name keeps it out
 * of every build: only {@code evals/assistant/run.mjs} starts it. With real keys it calls Voyage and Claude.
 */
class AssistantEvalRun extends AbstractIntegrationTest {

    /** @param fake stand-ins for Voyage and Claude, which gives each question its good answer */
    record Input(boolean fake, String model, String effort, List<Doc> documents, List<Case> questions) {}

    record Doc(String id, List<String> pages) {}

    record Case(String id, String question, List<Turn> history, Sample sample) {}

    record Sample(String text, List<Quote> citations) {}

    record Quote(String document, String quote) {}

    record Cited(String document, int page, String quote) {}

    record Output(
            String id,
            String error,
            String text,
            List<Cited> citations,
            int inputTokens,
            int cacheReadTokens,
            int outputTokens,
            double seconds) {}

    private final JsonMapper json = JsonMapper.shared();

    @Test
    void answerAll() throws IOException {
        Input input = json.readValue(
                Path.of(System.getProperty("healthpack.evals.in")).toFile(), Input.class);
        List<Output> answers = new ArrayList<>();
        try (ConfigurableApplicationContext service = start(input)) {
            UUID patient = OtherServices.patientWhoAllowsIt();
            Map<UUID, String> names = new HashMap<>();
            for (Doc document : input.documents()) {
                UUID id = OtherServices.document(patient, document.pages().toArray(String[]::new));
                names.put(id, document.id());
                service.getBean(DocumentIndex.class).read(patient, id);
            }
            for (Case question : input.questions()) {
                if (input.fake()) {
                    CLAUDE.does((request, events) -> give(question.sample(), request, events));
                }
                answers.add(answer(service.getBean(Assistant.class), patient, question, names));
            }
        }
        json.writeValue(Path.of(System.getProperty("healthpack.evals.out")).toFile(), answers);

        assertThat(answers).hasSameSizeAs(input.questions());
    }

    private static Output answer(Assistant assistant, UUID patient, Case question, Map<UUID, String> names) {
        long started = System.nanoTime();
        try {
            Answer answer = assistant.ask(
                    new Question(UUID.randomUUID(), patient, question.question(), question.history()), _ -> {});
            List<Cited> citations = answer.citations().stream()
                    .map(citation -> new Cited(names.get(citation.documentId()), citation.page(), citation.quote()))
                    .toList();
            return new Output(
                    question.id(),
                    null,
                    answer.text(),
                    citations,
                    answer.inputTokens(),
                    answer.cacheReadTokens(),
                    answer.outputTokens(),
                    secondsSince(started));
        } catch (RuntimeException e) {
            String problem = e.getClass().getSimpleName() + ": " + e.getMessage();
            return new Output(question.id(), problem, "", List.of(), 0, 0, 0, secondsSince(started));
        }
    }

    private static double secondsSince(long started) {
        return Math.round((System.nanoTime() - started) / 1e8) / 10.0;
    }

    /** The good answer, resting on the pieces that hold its quotes. Fails when one of them wasn't sent. */
    private static void give(Sample sample, FakeClaude.Request request, FakeClaude.Events events) throws IOException {
        List<String> pieces = request.documents().stream()
                .map(document -> document.path("source").path("data").asString())
                .toList();
        events.start();
        events.text(sample.text());
        for (Quote wanted : sample.citations()) {
            String holder = pieces.stream()
                    .filter(piece -> piece.contains(wanted.quote()))
                    .findFirst()
                    .orElseThrow(() -> new IOException("Nothing that was sent says: " + wanted.quote()));
            events.text("", pieces.indexOf(holder), wanted.quote());
        }
        events.end("end_turn");
    }

    private static ConfigurableApplicationContext start(Input input) {
        Map<String, String> settings = new HashMap<>();
        settings.put("server.port", "0");
        settings.put("spring.datasource.url", POSTGRES.getJdbcUrl());
        settings.put("spring.datasource.username", POSTGRES.getUsername());
        settings.put("spring.datasource.password", POSTGRES.getPassword());
        settings.put("healthpack.ai.questions-per-day", "100000");
        for (String service : new String[] {"identity", "patient", "document"}) {
            settings.put("spring.grpc.client.channel." + service + ".target", OtherServices.address());
        }
        if (input.fake()) {
            settings.put("healthpack.ai.voyage.base-url", VOYAGE.url());
            settings.put("healthpack.ai.claude.base-url", CLAUDE.url());
            // The stand-in's vectors know nothing about meaning
            settings.put("healthpack.ai.search.least-similarity", "-1");
        } else {
            settings.put("healthpack.ai.claude.api-key", System.getenv("ANTHROPIC_API_KEY"));
            settings.put("healthpack.ai.voyage.api-key", System.getenv("VOYAGE_API_KEY"));
        }
        if (!input.model().isEmpty()) {
            settings.put("healthpack.ai.claude.model", input.model());
        }
        if (!input.effort().isEmpty()) {
            settings.put("healthpack.ai.claude.effort", input.effort());
        }
        return new SpringApplicationBuilder(AiServiceApplication.class)
                .run(settings.entrySet().stream()
                        .map(setting -> "--" + setting.getKey() + "=" + setting.getValue())
                        .toArray(String[]::new));
    }
}
