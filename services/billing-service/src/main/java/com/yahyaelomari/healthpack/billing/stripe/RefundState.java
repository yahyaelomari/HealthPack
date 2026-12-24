package com.yahyaelomari.healthpack.billing.stripe;

/** Where the money is that we sent back. */
public enum RefundState {
    /** Stripe is still working on it. */
    PENDING,
    DONE,
    /** The money came back to us, for example because the card doesn't exist any more. */
    FAILED
}
