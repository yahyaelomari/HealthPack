package com.yahyaelomari.healthpack.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PageSplitterTest {

    @Test
    void aShortPageIsOnePieceWithoutEmptyLines() {
        assertThat(PageSplitter.split("  Lab report\n\n\n  Potassium 4.1  \n"))
                .containsExactly("Lab report\nPotassium 4.1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  \n\t\n "})
    void anEmptyPageIsNoPiece(String page) {
        assertThat(PageSplitter.split(page)).isEmpty();
    }

    @Test
    void aLongPageIsCutBetweenLinesAndThePiecesOverlap() {
        List<String> lines = IntStream.range(0, 100)
                .mapToObj(number -> "Row " + number + " of a long table with values in it")
                .toList();

        List<String> pieces = PageSplitter.split(String.join("\n", lines));

        assertThat(pieces)
                .hasSizeGreaterThan(2)
                .allSatisfy(piece -> assertThat(piece).hasSizeLessThanOrEqualTo(PageSplitter.LONGEST))
                // No row in halves
                .allSatisfy(piece -> assertThat(lines).containsAll(piece.lines().toList()));
        assertThat(pieces.stream().flatMap(String::lines).distinct()).containsExactlyElementsOf(lines);
        for (int next = 1; next < pieces.size(); next++) {
            String firstLine = pieces.get(next).lines().findFirst().orElseThrow();
            assertThat(pieces.get(next - 1)).contains(firstLine);
        }
    }

    @Test
    void aLineThatIsTooLongIsCutBetweenWords() {
        String line =
                IntStream.range(0, 1000).mapToObj(number -> "word" + number).collect(Collectors.joining(" "));

        List<String> pieces = PageSplitter.split(line);

        assertThat(pieces).allSatisfy(piece -> assertThat(piece).hasSizeLessThanOrEqualTo(PageSplitter.LONGEST));
        assertThat(String.join(" ", pieces)).isEqualTo(line);
    }

    @Test
    void aWordThatIsTooLongIsCutAnywhere() {
        String word = "x".repeat(2 * PageSplitter.LONGEST + 1);

        assertThat(PageSplitter.split(word)).extracting(String::length).containsExactly(1500, 1500, 1);
    }
}
