package com.yahyaelomari.healthpack.billing.domain;

/**
 * An amount in whole cents. Never a double: 0.1 + 0.2 isn't 0.3 there.
 *
 * @param currency three letters, such as EUR
 */
public record Money(long cents, String currency) {

    /** @throws IllegalArgumentException for another currency, because nobody can add euros and dollars */
    public Money plus(Money other) {
        if (!currency.equals(other.currency)) {
            throw new IllegalArgumentException("Can't add " + other.currency + " to " + currency);
        }
        return new Money(Math.addExact(cents, other.cents), currency);
    }

    public Money times(int quantity) {
        return new Money(Math.multiplyExact(cents, quantity), currency);
    }
}
