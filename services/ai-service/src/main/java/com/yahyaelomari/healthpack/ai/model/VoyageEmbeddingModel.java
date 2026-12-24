package com.yahyaelomari.healthpack.ai.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.yahyaelomari.healthpack.ai.config.AiProperties;
import com.yahyaelomari.healthpack.ai.exception.UnavailableException;
import com.yahyaelomari.healthpack.ai.exception.UnusableTextException;
import java.io.Serial;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Turns texts into vectors with Voyage AI. Texts about the same thing get vectors that point the same way. Spring AI has
 * no client for Voyage, so this is one, behind Spring AI's own interface.
 *
 * <p>No exception from here holds what Voyage said or what was sent: an error can quote the text, and both the log and
 * the traces would keep it.
 */
@Component
public class VoyageEmbeddingModel implements EmbeddingModel {

    /** The column in the database has this size too. */
    private static final int VECTOR_SIZE = 1024;

    /** Voyage takes 1,000 texts, but not more than 320,000 tokens together. */
    private static final int MOST_TEXTS = 100;

    private static final RetryPolicy ONLY_WHAT_CAN_PASS = RetryPolicy.builder()
            .maxRetries(2)
            .delay(Duration.ofMillis(500))
            .multiplier(4)
            .includes(BusyException.class)
            .build();

    private final RestClient http;
    private final AiProperties.Voyage settings;
    private final RetryTemplate retry = new RetryTemplate(ONLY_WHAT_CAN_PASS);

    /** @param builder with the timeouts from application.properties */
    public VoyageEmbeddingModel(RestClient.Builder builder, AiProperties properties) {
        this.settings = properties.voyage();
        this.http = builder.baseUrl(settings.baseUrl()).build();
    }

    /**
     * For pieces of documents. Voyage makes other vectors for a text to search in than for a question.
     *
     * @return one for each text, in the same order
     * @throws UnusableTextException when Voyage refuses a text
     * @throws UnavailableException when it is down, too slow or not set up
     */
    public List<float[]> embedDocuments(List<String> texts) {
        return embed(texts, "document");
    }

    /** For the question that is searched for. It throws the same exceptions. */
    public float[] embedQuestion(String question) {
        return embed(List.of(question), "query").getFirst();
    }

    /** For whoever uses this through Spring AI's interface. All texts count as parts of documents. */
    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<float[]> vectors = embedDocuments(request.getInstructions());
        return new EmbeddingResponse(IntStream.range(0, vectors.size())
                .mapToObj(position -> new Embedding(vectors.get(position), position))
                .toList());
    }

    @Override
    public float[] embed(Document document) {
        return embedDocuments(List.of(getEmbeddingContent(document))).getFirst();
    }

    @Override
    public int dimensions() {
        return VECTOR_SIZE;
    }

    private List<float[]> embed(List<String> texts, String inputType) {
        if (settings.apiKey().isBlank()) {
            throw new UnavailableException("VOYAGE_API_KEY is not set");
        }
        List<float[]> vectors = new ArrayList<>();
        for (int from = 0; from < texts.size(); from += MOST_TEXTS) {
            Request request = new Request(
                    texts.subList(from, Math.min(texts.size(), from + MOST_TEXTS)),
                    settings.model(),
                    inputType,
                    VECTOR_SIZE);
            vectors.addAll(retry.invoke(() -> send(request)));
        }
        return vectors;
    }

    private List<float[]> send(Request request) {
        Response response;
        try {
            response = http.post()
                    .uri("/embeddings")
                    .headers(headers -> headers.setBearerAuth(settings.apiKey()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(Response.class);
        } catch (RestClientResponseException e) {
            throw problemWith(e.getStatusCode());
        } catch (RestClientException e) {
            throw new UnavailableException(
                    "Voyage can't be reached: " + e.getClass().getSimpleName());
        }
        return vectorsIn(response, request.input().size());
    }

    private static RuntimeException problemWith(HttpStatusCode status) {
        if (status.value() == 429 || status.is5xxServerError()) {
            return new BusyException("Voyage answers " + status.value());
        }
        if (status.value() == 400 || status.value() == 422) {
            return new UnusableTextException("Voyage refuses it with " + status.value());
        }
        // A wrong key, for example. That can be repaired, so nothing is skipped because of it
        return new UnavailableException("Voyage answers " + status.value());
    }

    private static List<float[]> vectorsIn(Response response, int expected) {
        if (response == null || response.data() == null || response.data().size() != expected) {
            throw new UnavailableException("Voyage gave not one vector for each text");
        }
        return response.data().stream()
                .sorted(Comparator.comparingInt(Vector::index))
                .map(Vector::numbers)
                .toList();
    }

    private record Request(
            List<String> input,
            String model,
            @JsonProperty("input_type") String inputType,
            @JsonProperty("output_dimension") int outputDimension) {}

    private record Response(List<Vector> data) {}

    private record Vector(int index, List<Float> embedding) {

        private float[] numbers() {
            if (embedding == null || embedding.size() != VECTOR_SIZE || embedding.contains(null)) {
                throw new UnavailableException("Voyage gave a vector of the wrong size");
            }
            float[] numbers = new float[VECTOR_SIZE];
            for (int i = 0; i < numbers.length; i++) {
                numbers[i] = embedding.get(i);
            }
            return numbers;
        }
    }

    /** Too many requests or a problem at Voyage. That can be over in a second. */
    private static final class BusyException extends UnavailableException {

        @Serial
        private static final long serialVersionUID = 1L;

        private BusyException(String problem) {
            super(problem);
        }
    }
}
