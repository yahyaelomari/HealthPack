package com.yahyaelomari.healthpack.ai.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.ai.exception.UnavailableException;
import com.yahyaelomari.healthpack.ai.exception.UnusableTextException;
import com.yahyaelomari.healthpack.ai.support.FakeVoyage;
import com.yahyaelomari.healthpack.ai.support.Settings;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.document.Document;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** What goes to Voyage and what comes back, over real HTTP. */
class VoyageEmbeddingModelTest {

    private final FakeVoyage voyage = new FakeVoyage();
    private final VoyageEmbeddingModel model = modelWith("invented-key");

    @Test
    void theRequestIsTheOneThatVoyageDescribes() {
        model.embedDocuments(List.of("Potassium was normal."));
        model.embedQuestion("How was my potassium?");

        assertThat(voyage.requests()).hasSize(2);
        assertThat(voyage.requests()).allSatisfy(request -> {
            assertThat(request.path()).isEqualTo("/v1/embeddings");
            assertThat(request.authorization()).isEqualTo("Bearer invented-key");
        });
        assertThat(voyage.requests())
                .extracting(request -> request.body().toString())
                .containsExactly("""
                        {"input":["Potassium was normal."],"model":"voyage-3.5","input_type":"document",\
                        "output_dimension":1024}""", """
                        {"input":["How was my potassium?"],"model":"voyage-3.5","input_type":"query",\
                        "output_dimension":1024}""");
    }

    @Test
    void eachTextGetsItsOwnVectorAlsoInSeveralRequests() {
        List<String> texts = IntStream.range(0, 230)
                .mapToObj(number -> "letters" + "x".repeat(number))
                .toList();

        List<float[]> vectors = model.embedDocuments(texts);

        assertThat(voyage.requests())
                .extracting(request -> request.texts().size())
                .containsExactly(100, 100, 30);
        assertThat(vectors).hasSize(230);
        assertThat(vectors.get(229))
                .isEqualTo(model.embedDocuments(List.of(texts.get(229))).getFirst());
        assertThat(vectors.get(0)).isNotEqualTo(vectors.get(1)).hasSize(1024);
    }

    @Test
    void itWorksThroughTheInterfaceOfSpringAi() {
        assertThat(model.embed(new Document("Potassium"))).isEqualTo(model.embed("Potassium"));
        assertThat(model.embedForResponse(List.of("Potassium", "Sodium")).getResults())
                .hasSize(2);
        assertThat(model.dimensions()).isEqualTo(1024);
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 500, 503})
    void whatCanPassIsTriedAgain(int status) {
        voyage.failsWith(status, status);

        assertThat(model.embedQuestion("How was my potassium?")).hasSize(1024);

        assertThat(voyage.requests()).hasSize(3);
    }

    @Test
    void itGivesUpAfterTheThirdTime() {
        voyage.failsWith(503, 503, 503, 503);

        assertThatThrownBy(() -> model.embedQuestion("How was my potassium?"))
                .isInstanceOf(UnavailableException.class)
                .hasMessage("Voyage answers 503");

        assertThat(voyage.requests()).hasSize(3);
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 422})
    void aRefusedTextIsNotSentAgainAndNotQuoted(int status) {
        voyage.failsWith(status);

        assertThatThrownBy(() -> model.embedQuestion("How was my potassium?"))
                .isInstanceOf(UnusableTextException.class)
                .hasNoCause()
                .hasMessageNotContaining("potassium");

        assertThat(voyage.requests()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403})
    void aWrongKeyIsNoReasonToSkipAText(int status) {
        voyage.failsWith(status);

        assertThatThrownBy(() -> model.embedQuestion("How was my potassium?"))
                .isInstanceOf(UnavailableException.class)
                .hasNoCause();

        assertThat(voyage.requests()).hasSize(1);
    }

    @Test
    void itDoesNotWaitForever() {
        voyage.whileItThinks(() -> {
            try {
                Thread.sleep(3000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        assertThatThrownBy(() -> model.embedQuestion("How was my potassium?"))
                .isInstanceOf(UnavailableException.class)
                .hasMessageStartingWith("Voyage can't be reached");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"data\":[]}",
                "{\"data\":[{\"index\":0,\"embedding\":[0.1,0.2]}]}",
                "{\"data\":[{\"index\":0}]}",
                "this is not JSON"
            })
    void anAnswerThatMakesNoSenseIsNotUsed(String answer) {
        voyage.answersOnly(answer);

        assertThatThrownBy(() -> model.embedQuestion("How was my potassium?")).isInstanceOf(UnavailableException.class);
    }

    @Test
    void aVectorWithoutNumbersIsNotUsed() {
        voyage.answersOnly("{\"data\":[{\"index\":0,\"embedding\":[%s]}]}"
                .formatted(String.join(",", Collections.nCopies(1024, "null"))));

        assertThatThrownBy(() -> model.embedQuestion("How was my potassium?"))
                .isInstanceOf(UnavailableException.class)
                .hasMessage("Voyage gave a vector of the wrong size");
    }

    @Test
    void withoutAKeyNothingIsSent() {
        VoyageEmbeddingModel withoutKey = modelWith("");

        assertThatThrownBy(() -> withoutKey.embedQuestion("How was my potassium?"))
                .isInstanceOf(UnavailableException.class)
                .hasMessage("VOYAGE_API_KEY is not set");

        assertThat(voyage.requests()).isEmpty();
    }

    private VoyageEmbeddingModel modelWith(String key) {
        JdkClientHttpRequestFactory http = new JdkClientHttpRequestFactory();
        http.setReadTimeout(Duration.ofSeconds(2));
        return new VoyageEmbeddingModel(
                RestClient.builder().requestFactory(http), Settings.with(key, "http://localhost", voyage.url()));
    }
}
