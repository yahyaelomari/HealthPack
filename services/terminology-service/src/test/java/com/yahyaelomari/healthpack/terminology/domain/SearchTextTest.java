package com.yahyaelomari.healthpack.terminology.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SearchTextTest {

    @ParameterizedTest
    @CsvSource({
        "e119, DIAGNOSIS, E11.9",
        "E11.9, DIAGNOSIS, E11.9",
        "i10, DIAGNOSIS, I10",
        "s93401a, DIAGNOSIS, S93.401A",
        "flu, DIAGNOSIS, FLU",
        "2345-7, MEASUREMENT, 2345-7",
        "11289, INGREDIENT, 11289",
    })
    void aCodeIsFoundTheWayPeopleTypeIt(String typed, Category category, String code) {
        assertThat(new SearchText(typed).asCode(category)).isEqualTo(code);
    }

    @Test
    void wordsAreSplitOnceAndLimited() {
        assertThat(new SearchText("  High  blood\tpressure high ").words())
                .containsExactly("high", "blood", "pressure");
        assertThat(new SearchText("a b c d e f g h i j").words()).hasSize(8);
    }

    @Test
    void twoCharactersAreTooShort() {
        assertThat(new SearchText(" ab ").isTooShort()).isTrue();
        assertThat(new SearchText("abc").isTooShort()).isFalse();
    }
}
