package com.yahyaelomari.healthpack.billing.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.billing.support.AbstractPaymentTest;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.io.IOException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** What document-service gets for an issued invoice, compared with the example that its own test reads. */
class InvoicePdfTest extends AbstractPaymentTest {

    private static final JsonMapper JSON = JsonMapper.shared();

    @Test
    void anIssuedInvoiceBecomesADocument() throws IOException {
        UUID invoice = draft();
        assertThat(commands()).isEmpty();

        invoiceService.issue(invoice);

        assertThat(commands()).containsExactly("invoice");
        JsonNode command = JSON.readTree(jdbc.sql("SELECT data FROM outbox_message WHERE queue = 'pdf.render'")
                .query(String.class)
                .single());
        assertThat(command).isEqualTo(JSON.readTree("""
                {"idempotencyKey": "invoice:%s", "type": "INVOICE", "patientId": "%s",
                 "content": {
                    "number": "2026-000001", "issuedOn": "2026-07-01", "dueOn": "2026-07-31", "currency": "EUR",
                    "lines": [{"description": "Visit at the clinic", "quantity": 1, "unitCents": 6500, "totalCents": 6500}],
                    "totalCents": 6500, "timeZone": "UTC"}}""".formatted(invoice, patient)));
        JsonNode example = JSON.readTree(new ClassPathResource("messages/pdf-render-invoice.json").getInputStream());
        assertThat(command.propertyNames()).isEqualTo(example.propertyNames());
        assertThat(command.at("/content").propertyNames())
                .isEqualTo(example.at("/content").propertyNames());
        assertThat(command.at("/content/lines/0").propertyNames())
                .isEqualTo(example.at("/content/lines/0").propertyNames());
    }

    @Test
    void whatIsNotIssuedHasNoDocumentAndNothingIsAskedForTwice() {
        UUID invoice = draft();
        invoiceService.markVoid(draft(), "never issued");
        assertThat(commands()).isEmpty();
        invoiceService.issue(invoice);

        assertThatThrownBy(() -> invoiceService.issue(invoice)).isInstanceOf(StatusConflictException.class);
        // The document stays as it is. Only the page beside it says that nobody has to pay any more
        invoiceService.markVoid(invoice, "a private reason");

        assertThat(commands()).containsExactly("invoice");
    }
}
