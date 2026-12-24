package com.yahyaelomari.healthpack.billing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class MoneyTest {

    private static final Money TEN_CENTS = new Money(10, "EUR");

    @Test
    void amountsAreExact() {
        assertThat(TEN_CENTS.plus(new Money(20, "EUR"))).isEqualTo(new Money(30, "EUR"));
        assertThat(TEN_CENTS.times(3)).isEqualTo(new Money(30, "EUR"));
    }

    @Test
    void twoCurrenciesAreNeverAdded() {
        Money dollars = new Money(10, "USD");

        assertThatThrownBy(() -> TEN_CENTS.plus(dollars))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Can't add USD to EUR");
    }

    @Test
    void anAmountThatIsTooLargeIsAnErrorAndNotAWrongNumber() {
        Money most = new Money(Long.MAX_VALUE, "EUR");

        assertThatThrownBy(() -> most.plus(TEN_CENTS)).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> most.times(2)).isInstanceOf(ArithmeticException.class);
    }
}
