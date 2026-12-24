package com.yahyaelomari.healthpack.billing.stripe;

import com.stripe.model.checkout.Session;
import com.yahyaelomari.healthpack.billing.domain.Money;
import jakarta.annotation.Nullable;
import java.util.Locale;

/**
 * What we need to know of one of Stripe's payment pages. The rest stays there: Stripe also knows the name and the e-mail
 * address that the patient typed in.
 *
 * @param paymentId our ID, which we gave Stripe. Null or anything else if somebody else made the page
 * @param url null once the page is closed
 * @param paymentIntentId Stripe's ID of the money, null until somebody paid
 */
public record CheckoutSession(
        String id,
        @Nullable String paymentId,
        @Nullable String url,
        State state,
        Money amount,
        @Nullable String paymentIntentId) {

    /** What happened on the page. */
    public enum State {
        OPEN,
        PAID,
        EXPIRED,
        /** The patient is done, but Stripe doesn't have the money yet. With a card that doesn't happen. */
        UNCLEAR
    }

    static CheckoutSession of(Session session) {
        return new CheckoutSession(
                session.getId(),
                session.getClientReferenceId(),
                session.getUrl(),
                stateOf(session),
                new Money(session.getAmountTotal(), session.getCurrency().toUpperCase(Locale.ROOT)),
                session.getPaymentIntent());
    }

    private static State stateOf(Session session) {
        if ("paid".equals(session.getPaymentStatus())) {
            return State.PAID;
        }
        return switch (session.getStatus()) {
            case "open" -> State.OPEN;
            case "expired" -> State.EXPIRED;
            default -> State.UNCLEAR;
        };
    }
}
