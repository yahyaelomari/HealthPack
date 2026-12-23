package com.yahyaelomari.healthpack.terminology.domain;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** What someone typed into a search field, in lower case. */
public record SearchText(String text) {

    private static final int SHORTEST = 3; // two letters are in a quarter of all texts
    private static final int MOST_WORDS = 8; // each one is a condition in the query
    private static final Pattern ICD_WITHOUT_DOT = Pattern.compile("[A-Z][0-9][0-9A-Z][0-9A-Z]{1,4}");

    public SearchText {
        text = text.strip().toLowerCase(Locale.ROOT);
    }

    public boolean isTooShort() {
        return text.length() < SHORTEST;
    }

    public List<String> words() {
        return Arrays.stream(text.split("\\s+")).distinct().limit(MOST_WORDS).toList();
    }

    /** Codes are upper case. An ICD-10 code has a dot after the third character, which many leave out. */
    public String asCode(Category category) {
        String code = text.toUpperCase(Locale.ROOT);
        return category == Category.DIAGNOSIS && ICD_WITHOUT_DOT.matcher(code).matches()
                ? code.substring(0, 3) + "." + code.substring(3)
                : code;
    }
}
