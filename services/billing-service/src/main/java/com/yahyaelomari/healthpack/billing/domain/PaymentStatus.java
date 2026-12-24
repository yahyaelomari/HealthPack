package com.yahyaelomari.healthpack.billing.domain;

import java.util.Set;

/** How far a payment got. */
public enum PaymentStatus {
    /** Saved here. Whether Stripe knows it already isn't certain. */
    STARTED,
    /** Stripe shows the patient a page. */
    WAITING,
    /** The money is here, and the invoice is paid with it. */
    PAID,
    /** Nobody paid, and the page is closed. */
    EXPIRED,
    /** The money is here, but the invoice couldn't take it. It has to go back. */
    REFUNDING,
    /** The money went back. */
    REFUNDED,
    /** We couldn't find out or finish it. A person has to look at it. */
    FAILED;

    /** The patient may be paying right now. */
    public static final Set<PaymentStatus> OPEN = Set.of(STARTED, WAITING);
}
