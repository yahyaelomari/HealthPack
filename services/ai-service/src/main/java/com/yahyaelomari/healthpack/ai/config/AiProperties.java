package com.yahyaelomari.healthpack.ai.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param questionsPerDay for each patient
 * @param zone where the clinic is, because it says when a day begins
 * @param longestAnswer from the question to the last word
 * @param keepQuestions after this a question and its answer are deleted
 */
@Validated
@ConfigurationProperties("healthpack.ai")
public record AiProperties(
        @Valid @NotNull Claude claude,
        @Valid @NotNull Voyage voyage,
        @Valid @NotNull Search search,
        @Min(1) int questionsPerDay,
        @NotNull ZoneId zone,
        @NotNull Duration longestAnswer,
        @NotNull Duration keepQuestions) {

    /** Without both there is nothing to answer with. */
    public boolean hasKeys() {
        return !claude.apiKey.isBlank() && !voyage.apiKey.isBlank();
    }

    /**
     * @param apiKey empty when the clinic has none yet
     * @param baseUrl where Claude answers. Tests put a stand-in there
     * @param effort how much it thinks before it answers: low, medium, high, xhigh or max
     * @param maxTokens for its thinking and the answer together
     */
    public record Claude(
            @NotNull String apiKey,
            @NotBlank String baseUrl,
            @NotBlank String model,
            @NotBlank String effort,
            @Min(1) int maxTokens) {

        /** Without the key, because a record would print it. */
        @Override
        public String toString() {
            return "Claude[baseUrl=" + baseUrl + ", model=" + model + ", effort=" + effort + "]";
        }
    }

    /**
     * @param apiKey empty when the clinic has none yet
     * @param baseUrl where Voyage answers. Tests put a stand-in there
     */
    public record Voyage(
            @NotNull String apiKey,
            @NotBlank String baseUrl,
            @NotBlank String model) {

        /** Without the key, because a record would print it. */
        @Override
        public String toString() {
            return "Voyage[baseUrl=" + baseUrl + ", model=" + model + "]";
        }
    }

    /**
     * @param mostPieces how many pieces Claude gets to read for one question
     * @param leastSimilarity between the question and a piece, from -1 to 1. A piece below it is left out
     */
    public record Search(
            @Min(1) int mostPieces,
            @DecimalMin("-1") @DecimalMax("1") double leastSimilarity) {}
}
