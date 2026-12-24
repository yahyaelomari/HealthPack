package com.yahyaelomari.healthpack.billing.stripe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import com.stripe.net.Webhook;
import com.yahyaelomari.healthpack.billing.config.StripeProperties;
import com.yahyaelomari.healthpack.billing.domain.Money;
import com.yahyaelomari.healthpack.billing.exception.UnprovenEventException;
import com.yahyaelomari.healthpack.billing.stripe.CheckoutSession.State;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Anybody can call the webhook. Only what Stripe signed, and lately, gets further than this. */
class StripeEventReaderTest {

    private static final Instant NOW = Instant.parse("2026-07-01T10:00:00Z");
    private static final String SECRET = "not-a-real-secret";

    /** The version is an old one. The name is what the patient typed in on Stripe's page. */
    private static final String PAID = """
            {"id": "evt_1", "object": "event", "type": "checkout.session.completed", "api_version": "2019-05-16",
             "data": {"object": {
                "id": "cs_1", "object": "checkout.session", "client_reference_id": "our-id", "status": "complete",
                "payment_status": "paid", "amount_total": 6500, "currency": "eur", "payment_intent": "pi_1",
                "customer_details": {"name": "Zoë Invented"}}}}""";

    private final StripeEventReader reader = readerWith(SECRET);

    @Test
    void anEventThatStripeSignedIsRead() {
        StripeEvent event = read(PAID, signature(PAID, SECRET, NOW)).orElseThrow();

        assertThat(event)
                .extracting(StripeEvent::id, StripeEvent::type, StripeEvent::paymentId)
                .containsExactly("evt_1", "checkout.session.completed", "our-id");
        assertThat(event.session().get())
                .isEqualTo(new CheckoutSession("cs_1", null, State.PAID, new Money(6500, "EUR"), "pi_1"));
    }

    @Test
    void whatWeDontNeedIsPassedOver() {
        String other = PAID.replace("checkout.session.completed", "customer.created");

        assertThat(read(other, signature(other, SECRET, NOW))).isEmpty();
    }

    /** An answer that isn't a 200 makes Stripe send it again, and the scheduled job asks Stripe itself. */
    @Test
    void anEventThatCantBeReadIsNotTakenSilently() {
        String broken = PAID.replace("6500", "\"a lot\"");
        String signature = signature(broken, SECRET, NOW);

        assertThatExceptionOfType(IllegalStateException.class)
                .isThrownBy(() -> read(broken, signature))
                .withMessageContaining("evt_1")
                .withMessageNotContaining("Zoë");
    }

    @Test
    void anEventIsWorthlessAfterFiveMinutes() {
        assertThat(read(PAID, signature(PAID, SECRET, NOW.minusSeconds(300)))).isPresent();
        assertUnproven(PAID, signature(PAID, SECRET, NOW.minusSeconds(301)));
    }

    @Test
    void oneChangedCharacterIsEnoughToRefuseIt() {
        assertUnproven(PAID.replace("6500", "6501"), signature(PAID, SECRET, NOW));
        assertUnproven(PAID + " ", signature(PAID, SECRET, NOW));
    }

    @Test
    void anotherSecretProvesNothing() {
        assertUnproven(PAID, signature(PAID, "another-secret", NOW));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {"", " ", "t", "t=", "t=now", "t=1782900000", "v1", "v1=00", "t=1782900000,v1=00", "nonsense"})
    void aSignatureThatIsNoneIsRefusedAndBreaksNothing(String signature) {
        assertUnproven(PAID, signature);
    }

    @Test
    void withoutASecretNobodyIsBelieved() {
        StripeEventReader unprepared = readerWith("");
        byte[] body = PAID.getBytes(StandardCharsets.UTF_8);
        String signature = signature(PAID, SECRET, NOW);

        assertThatExceptionOfType(UnprovenEventException.class).isThrownBy(() -> unprepared.read(body, signature));
    }

    private Optional<StripeEvent> read(String body, String signature) {
        return reader.read(body.getBytes(StandardCharsets.UTF_8), signature);
    }

    private void assertUnproven(String body, String signature) {
        assertThatExceptionOfType(UnprovenEventException.class).isThrownBy(() -> read(body, signature));
    }

    private static StripeEventReader readerWith(String secret) {
        return new StripeEventReader(
                new StripeProperties("", secret, "http://localhost", "http://localhost"),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static String signature(String body, String secret, Instant when) {
        try {
            return Webhook.Signature.generateSignatureHeader(body, secret, when.getEpochSecond());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
