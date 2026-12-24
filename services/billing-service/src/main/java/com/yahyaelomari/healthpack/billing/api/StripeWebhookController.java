package com.yahyaelomari.healthpack.billing.api;

import com.yahyaelomari.healthpack.billing.exception.UnprovenEventException;
import com.yahyaelomari.healthpack.billing.service.PaymentSaga;
import com.yahyaelomari.healthpack.billing.stripe.StripeEventReader;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Where Stripe tells us what happened. It has no login, so the signature is what proves that it is Stripe. */
@RestController
@RequestMapping("/api/v1/webhooks/stripe")
@RequiredArgsConstructor
public class StripeWebhookController {

    /** Anybody can call this, so nobody gets to fill our memory. An event about a page has a few thousand bytes. */
    private static final int LONGEST_BODY = 256 * 1024;

    private final StripeEventReader events;
    private final PaymentSaga saga;

    /** Any answer but a 200 makes Stripe send the event again later. */
    @PostMapping
    @SecurityRequirements // none
    public void receive(
            @Parameter(hidden = true) InputStream body,
            @RequestHeader(name = "Stripe-Signature", required = false) @Nullable String signature)
            throws IOException {
        byte[] exactly = body.readNBytes(LONGEST_BODY + 1);
        if (exactly.length > LONGEST_BODY) {
            throw new UnprovenEventException();
        }
        events.read(exactly, signature).ifPresent(saga::take);
    }
}
