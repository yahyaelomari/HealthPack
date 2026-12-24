package com.yahyaelomari.healthpack.billing.stripe;

import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import com.yahyaelomari.healthpack.billing.config.StripeProperties;
import com.yahyaelomari.healthpack.billing.exception.UnprovenEventException;
import jakarta.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Reads what Stripe sends us, once it is proven that Stripe sent it. */
@Component
@RequiredArgsConstructor
public class StripeEventReader {

    /** An event that somebody caught on its way is worthless after this. */
    private static final Duration TOLERANCE = Duration.ofMinutes(5);

    private static final Set<String> WE_NEED = Set.of(
            "checkout.session.completed", "checkout.session.async_payment_succeeded", "checkout.session.expired");

    private final StripeProperties settings;
    private final Clock clock;

    /**
     * @param body exactly as it arrived, because the signature is about each byte
     * @return nothing for a type that we don't need
     */
    public Optional<StripeEvent> read(byte[] body, @Nullable String signature) {
        Event event = proven(new String(body, StandardCharsets.UTF_8), signature);
        if (!WE_NEED.contains(event.getType())) {
            return Optional.empty();
        }
        try {
            // "Unsafe" means that Stripe may write events in another version of its API than this library knows. The
            // safe way would drop such an event without a word
            Session page = (Session) event.getDataObjectDeserializer().deserializeUnsafe();
            return Optional.of(new StripeEvent(
                    event.getId(), event.getType(), page.getClientReferenceId(), () -> CheckoutSession.of(page)));
        } catch (EventDataObjectDeserializationException e) {
            throw new IllegalStateException("Stripe's event " + event.getId() + " can't be read", e);
        }
    }

    private Event proven(String body, @Nullable String signature) {
        if (signature == null) {
            throw new UnprovenEventException();
        }
        try {
            return Webhook.constructEvent(body, signature, settings.webhookSecret(), TOLERANCE.toSeconds(), clock);
        } catch (SignatureVerificationException | IllegalArgumentException | ArrayIndexOutOfBoundsException _) {
            // The last two come from the library, for a header such as "t" or "t=now"
            throw new UnprovenEventException();
        }
    }
}
