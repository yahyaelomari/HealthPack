package com.yahyaelomari.healthpack.billing.support;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.stripe.net.Webhook;
import com.yahyaelomari.healthpack.billing.api.dto.InvoiceResponse;
import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.domain.InvoiceStatus;
import com.yahyaelomari.healthpack.billing.domain.Payment;
import com.yahyaelomari.healthpack.billing.domain.PaymentStatus;
import com.yahyaelomari.healthpack.billing.repository.InvoiceRepository;
import com.yahyaelomari.healthpack.billing.repository.PaymentRepository;
import com.yahyaelomari.healthpack.billing.repository.PriceRepository;
import com.yahyaelomari.healthpack.billing.service.InvoiceService;
import com.yahyaelomari.healthpack.common.security.LinkedPatientLookup;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The whole service with a stand-in for Stripe, and a clock that moves only when a test says so. The scheduled job is off:
 * a test calls it when it wants to know what happens after a crash.
 */
@SpringBootTest(
        properties = {
            "healthpack.stripe.api-key=not-a-real-key",
            "healthpack.stripe.webhook-secret=" + AbstractPaymentTest.WEBHOOK_SECRET
        })
@AutoConfigureMockMvc
public abstract class AbstractPaymentTest extends AbstractIntegrationTest {

    protected static final String WEBHOOK_SECRET = "not-a-real-secret";
    protected static final FakeStripe STRIPE = new FakeStripe();
    protected static final long VISIT_CENTS = 6500;

    protected final UUID patient = UUID.randomUUID();

    @Autowired
    protected InvoiceService invoiceService;

    @Autowired
    protected InvoiceRepository invoices;

    @Autowired
    protected PaymentRepository payments;

    @Autowired
    protected JdbcClient jdbc;

    @Autowired
    private PriceRepository prices;

    @MockitoBean
    protected LinkedPatientLookup logins;

    @MockitoBean
    private Clock clock;

    private Instant now;

    @DynamicPropertySource
    static void useTheFake(DynamicPropertyRegistry properties) {
        properties.add("healthpack.stripe.api-base", STRIPE::url);
    }

    @BeforeEach
    void startClean() {
        STRIPE.reset();
        emptyTheTables();
        when(logins.patientOf(any())).thenReturn(Optional.of(patient));
        now = Instant.parse("2026-07-01T10:00:00Z");
        passes(Duration.ZERO);
    }

    /** The other tests use the same database, and one of them has the job on that sends what waits in the outbox. */
    @AfterEach
    void emptyTheTables() {
        jdbc.sql("TRUNCATE claim, payment, stripe_event, invoice_line, invoice, invoice_counter, outbox_event,"
                        + " outbox_message")
                .update();
    }

    protected void passes(Duration time) {
        now = now.plus(time);
        when(clock.instant()).thenReturn(now);
        when(clock.millis()).thenReturn(now.toEpochMilli());
    }

    protected Instant now() {
        return now;
    }

    protected UUID draft() {
        Invoice draft = Invoice.builder()
                .encounterId(UUID.randomUUID())
                .patientId(patient)
                .currency("EUR")
                .build();
        draft.addLine(prices.findById("VISIT-AMB").orElseThrow(), 1);
        return invoices.saveAndFlush(draft).getId();
    }

    protected UUID issued() {
        UUID id = draft();
        invoiceService.issue(id);
        jdbc.sql("DELETE FROM outbox_event").update();
        jdbc.sql("DELETE FROM outbox_message").update();
        return id;
    }

    protected InvoiceStatus statusOfInvoice(UUID id) {
        return invoice(id).status();
    }

    protected InvoiceResponse invoice(UUID id) {
        return invoiceService.findById(id);
    }

    protected Payment payment(UUID id) {
        return payments.findById(id).orElseThrow();
    }

    protected PaymentStatus statusOf(UUID payment) {
        return payment(payment).getStatus();
    }

    /** The types of the facts that wait to be published, in their order. */
    protected List<String> facts() {
        return jdbc.sql("SELECT event ->> 'type' FROM outbox_event ORDER BY position")
                .query(String.class)
                .list();
    }

    protected List<JsonNode> wholeFacts() {
        return jdbc.sql("SELECT event FROM outbox_event ORDER BY position").query(String.class).list().stream()
                .map(JsonMapper.shared()::readTree)
                .toList();
    }

    /** The types of the commands that wait to be sent, in their order. */
    protected List<String> commands() {
        return jdbc.sql("SELECT type FROM outbox_message ORDER BY position")
                .query(String.class)
                .list();
    }

    protected String signatureOf(String body) {
        return signatureOf(body, now);
    }

    protected static String signatureOf(String body, Instant when) {
        try {
            return Webhook.Signature.generateSignatureHeader(body, WEBHOOK_SECRET, when.getEpochSecond());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
