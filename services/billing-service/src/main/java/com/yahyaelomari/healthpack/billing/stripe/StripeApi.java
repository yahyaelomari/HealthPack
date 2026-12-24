package com.yahyaelomari.healthpack.billing.stripe;

import com.stripe.StripeClient;
import com.stripe.exception.CardException;
import com.stripe.exception.IdempotencyException;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.Refund;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.RefundCreateParams;
import com.stripe.param.RefundListParams;
import com.stripe.param.checkout.SessionCreateParams;
import com.stripe.service.RefundService;
import com.stripe.service.checkout.SessionService;
import com.yahyaelomari.healthpack.billing.config.StripeProperties;
import com.yahyaelomari.healthpack.billing.domain.Money;
import com.yahyaelomari.healthpack.billing.exception.PaymentsNotSetUpException;
import com.yahyaelomari.healthpack.billing.exception.StripeFailedException;
import com.yahyaelomari.healthpack.billing.exception.StripeRefusedException;
import com.yahyaelomari.healthpack.billing.exception.StripeUnavailableException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** Talks to Stripe with its own Java library. */
@Slf4j
@Component
public class StripeApi implements StripeGateway {

    // A patient waits for the answer. With the one retry it is half a minute at most, see Payment.TIME_TO_OPEN
    private static final int CONNECT_MILLIS = 2_000;
    private static final int READ_MILLIS = 10_000;
    private static final int RETRIES = 1;

    private final StripeProperties settings;
    private final SessionService sessions;
    private final RefundService refunds;

    public StripeApi(StripeProperties settings) {
        this.settings = settings;
        StripeClient client = StripeClient.builder()
                .setApiKey(settings.apiKey())
                .setApiBase(settings.apiBase())
                .setConnectTimeout(CONNECT_MILLIS)
                .setReadTimeout(READ_MILLIS)
                .setMaxNetworkRetries(RETRIES)
                .build();
        this.sessions = client.v1().checkout().sessions();
        this.refunds = client.v1().refunds();
    }

    @Override
    public void requireSetUp() {
        if (settings.apiKey().isBlank()) {
            throw new PaymentsNotSetUpException();
        }
    }

    @Override
    public CheckoutSession open(String key, UUID paymentId, UUID invoiceId, String invoiceNumber, Money amount) {
        String invoicePage = settings.returnUrl() + "/" + invoiceId;
        // Stripe refuses the same key with other values, so all of them have to be the same each time
        SessionCreateParams page = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.PAYMENT)
                // A card pays at once. A bank transfer can take days, and could still fail after them
                .addPaymentMethodType(SessionCreateParams.PaymentMethodType.CARD)
                // Otherwise Stripe may offer other currencies than the one on the invoice
                .setAdaptivePricing(SessionCreateParams.AdaptivePricing.builder()
                        .setEnabled(false)
                        .build())
                // Comes back in every event, so an event finds its payment before we have saved Stripe's answer
                .setClientReferenceId(paymentId.toString())
                .addLineItem(lineOf(invoiceNumber, amount))
                .setSuccessUrl(invoicePage + "?paid")
                .setCancelUrl(invoicePage)
                .build();
        return ask(() -> CheckoutSession.of(sessions.create(page, onceFor(key))));
    }

    @Override
    public CheckoutSession close(String sessionId) {
        return ask(() -> {
            Session page = sessions.retrieve(sessionId);
            return CheckoutSession.of("open".equals(page.getStatus()) ? expire(sessionId) : page);
        });
    }

    @Override
    public RefundState refund(String key, String paymentIntentId) {
        return ask(() -> {
            // Stripe forgets a key after a day. What it did it never forgets, and a person can have sent it back too
            RefundListParams ofThisMoney =
                    RefundListParams.builder().setPaymentIntent(paymentIntentId).build();
            List<Refund> earlier = refunds.list(ofThisMoney).getData();
            if (!earlier.isEmpty()) {
                return stateOf(earlier.getFirst());
            }
            RefundCreateParams everything = RefundCreateParams.builder()
                    .setPaymentIntent(paymentIntentId)
                    .build();
            return sendBack(everything, "refund-" + key);
        });
    }

    private RefundState sendBack(RefundCreateParams everything, String key) throws StripeException {
        try {
            return stateOf(refunds.create(everything, onceFor(key)));
        } catch (InvalidRequestException e) {
            if (!"charge_already_refunded".equals(e.getCode())) {
                throw e;
            }
            // Since we looked, it went back. How it stands with that refund, the next look tells
            return RefundState.PENDING;
        }
    }

    private Session expire(String sessionId) throws StripeException {
        try {
            return sessions.expire(sessionId);
        } catch (InvalidRequestException _) {
            // Since we looked, somebody paid or the page ran out
            return sessions.retrieve(sessionId);
        }
    }

    private static SessionCreateParams.LineItem lineOf(String invoiceNumber, Money amount) {
        return SessionCreateParams.LineItem.builder()
                .setQuantity(1L)
                .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                        .setCurrency(amount.currency().toLowerCase(Locale.ROOT))
                        .setUnitAmount(amount.cents())
                        .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                .setName("Invoice " + invoiceNumber)
                                .build())
                        .build())
                .build();
    }

    private static RequestOptions onceFor(String key) {
        return RequestOptions.builder().setIdempotencyKey(key).build();
    }

    private static RefundState stateOf(Refund refund) {
        return switch (refund.getStatus()) {
            case "succeeded" -> RefundState.DONE;
            case "failed", "canceled" -> RefundState.FAILED;
            default -> RefundState.PENDING;
        };
    }

    private <T> T ask(Question<T> question) {
        requireSetUp();
        try {
            return question.ask();
        } catch (InvalidRequestException | IdempotencyException | CardException e) {
            log.warn("Stripe refused request {}: {}", e.getRequestId(), e.getCode());
            throw new StripeRefusedException(e);
        } catch (StripeException e) {
            // No connection, an error on their side, too many requests, or a wrong key, which a person can correct
            log.warn("Stripe gave no answer: {}", e.getClass().getSimpleName());
            if (e.getStatusCode() >= 500) {
                throw new StripeFailedException(e);
            }
            throw new StripeUnavailableException(e);
        }
    }

    private interface Question<T> {
        T ask() throws StripeException;
    }
}
