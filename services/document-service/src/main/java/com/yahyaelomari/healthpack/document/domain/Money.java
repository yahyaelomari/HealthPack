package com.yahyaelomari.healthpack.document.domain;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.Currency;
import java.util.Locale;
import java.util.Objects;

/** Amounts arrive as whole cents and stay that way until they are printed. Never a double: 0.1 + 0.2 isn't 0.3 there. */
final class Money {

    private Money() {}

    /** @throws IllegalArgumentException when no country has this currency */
    static void requireKnown(String currency) {
        Currency.getInstance(Objects.requireNonNull(currency, "currency is required"));
    }

    /** "€1,250.00", as in the web app. */
    static String inWords(long cents, String currency) {
        // A new one each time, because it can't be shared between threads
        NumberFormat format = NumberFormat.getCurrencyInstance(Locale.UK);
        format.setCurrency(Currency.getInstance(currency));
        return format.format(BigDecimal.valueOf(cents, 2));
    }
}
