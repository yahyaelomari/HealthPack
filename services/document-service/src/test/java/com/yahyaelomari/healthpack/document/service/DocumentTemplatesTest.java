package com.yahyaelomari.healthpack.document.service;

import static com.yahyaelomari.healthpack.document.support.TestPdf.textOf;
import static org.assertj.core.api.Assertions.assertThat;

import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.Invoice;
import com.yahyaelomari.healthpack.document.domain.InvoiceLine;
import com.yahyaelomari.healthpack.document.domain.LabReport;
import com.yahyaelomari.healthpack.document.domain.LabReport.Flag;
import com.yahyaelomari.healthpack.document.domain.LabReport.Value;
import com.yahyaelomari.healthpack.document.domain.Prescription;
import com.yahyaelomari.healthpack.document.domain.Receipt;
import com.yahyaelomari.healthpack.document.support.PdfA;
import com.yahyaelomari.healthpack.document.support.TestPdf;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** What the documents say, made from the same examples that the services which ask for them are tested with. */
class DocumentTemplatesTest {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
    private static final Instant NINE = Instant.parse("2099-01-12T09:00:00Z");

    @ParameterizedTest
    @ValueSource(
            strings = {
                "pdf-render-lab-report.json",
                "pdf-render-prescription.json",
                "pdf-render-invoice.json",
                "pdf-render-receipt.json"
            })
    void eachIsAnArchiveFileAndSaysWhoItIsFor(String example) {
        byte[] pdf = TestPdf.of(example);

        assertThat(PdfA.violations(pdf)).isEmpty();
        assertThat(textOf(pdf))
                .contains("HealthPack Clinic", "Patient Pat Jones", "Patient number P-2026-000001")
                .contains("This document was made on 1 January 2099, 09:15", "Page 1 of 1");
    }

    @Test
    void aLabReportSaysInWordsWhatIsNotNormal() {
        // In a narrow column the words go over two lines
        assertThat(textOf(TestPdf.of("pdf-render-lab-report.json")).replaceAll("\\s+", " "))
                .contains("Test Basic metabolic panel", "Ordered by Dr. Jamie Doe")
                .contains("Reported 12 January 2099, 11:00 (Europe/Paris)")
                .contains("Potassium 6.9 mmol/L 3.5 to 5.1 Far above normal 12 Jan 2099, 09:30")
                // The laboratory gave no range for it, and that isn't the same as normal
                .contains("Sodium 141 mmol/L Not given No normal range given Not given")
                .doesNotContain("CRITICAL_HIGH", "null");
    }

    @ParameterizedTest
    @CsvSource({
        "NORMAL,        Normal",
        "LOW,           Below normal",
        "HIGH,          Above normal",
        "CRITICAL_LOW,  Far below normal",
        "CRITICAL_HIGH, Far above normal",
        ",              No normal range given",
    })
    void everyFlagHasItsWords(Flag flag, String words) {
        byte[] pdf = TestPdf.of(
                DocumentType.LAB_REPORT, reportOf(List.of(new Value("Sodium", "4.10", "mmol/L", null, flag, NINE))));

        assertThat(textOf(pdf).replaceAll("\\s+", " ")).contains("Sodium 4.10 mmol/L Not given " + words + " 12 Jan");
    }

    @Test
    void aLongLabReportGoesOverSeveralPagesAndEachHasTheHeadOfTheTable() throws IOException {
        byte[] pdf = TestPdf.longLabReport();

        assertThat(PdfA.violations(pdf)).isEmpty();
        try (PDDocument document = Loader.loadPDF(pdf)) {
            assertThat(document.getNumberOfPages()).isGreaterThan(1);
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                PDFTextStripper reader = new PDFTextStripper();
                reader.setStartPage(page);
                reader.setEndPage(page);
                assertThat(reader.getText(document))
                        .contains("Measured Result Normal range")
                        .contains("Page " + page + " of " + document.getNumberOfPages());
            }
        }
        assertThat(textOf(pdf))
                .contains(IntStream.rangeClosed(1, 60)
                        .mapToObj(number -> "Value " + number + " ")
                        .toList());
    }

    @Test
    void aPrescriptionSaysWhatToHandOutAndHowToTakeIt() {
        assertThat(textOf(TestPdf.of("pdf-render-prescription.json")))
                .contains("Prescribed by Dr. Jamie Doe", "Prescribed on 11 January 2099")
                .contains("Drug amoxicillin 500 MG Oral Capsule")
                .contains("How to take it One capsule three times a day for 7 days")
                .contains("Quantity 21, enough for 7 days", "Refills None")
                .contains("whether this prescription is still valid");
    }

    @Test
    void aPrescriptionForOneDayWithRefills() {
        Prescription content = new Prescription(
                UUID.randomUUID(), "A drug", "Once", 1, 1, 2, Instant.parse("2099-01-11T23:30:00Z"), PARIS);

        assertThat(textOf(TestPdf.of(DocumentType.PRESCRIPTION, content)))
                .contains("Quantity 1, enough for 1 day\n", "Refills 2")
                // Half past midnight in Paris, so the next day
                .contains("Prescribed on 12 January 2099");
    }

    @Test
    void anInvoiceSaysWhatToPayAndUntilWhen() {
        assertThat(textOf(TestPdf.of("pdf-render-invoice.json")))
                .contains("Invoice 2099-000001", "Issued on 12 January 2099", "Please pay by 11 February 2099")
                .contains("Description Quantity Price Amount", "Visit at the clinic 1 €65.00 €65.00", "Total €65.00");
    }

    @Test
    void amountsAreWrittenOutFromWholeCents() {
        Invoice content = new Invoice(
                "2099-000002",
                LocalDate.of(2099, 1, 12),
                LocalDate.of(2099, 2, 11),
                "USD",
                List.of(
                        new InvoiceLine("Something small", 3, 5, 15),
                        new InvoiceLine("Something big", 1, 123_456_789, 123_456_789)),
                123_456_804,
                PARIS);

        assertThat(textOf(TestPdf.of(DocumentType.INVOICE, content)))
                .contains("Something small 3 US$0.05 US$0.15")
                .contains("Something big 1 US$1,234,567.89 US$1,234,567.89")
                .contains("Total US$1,234,568.04");
    }

    @Test
    void aReceiptSaysWhatWasPaidAndWhatAnInsurerTookOver() {
        assertThat(textOf(TestPdf.of("pdf-render-receipt.json")))
                .contains("Invoice 2099-000001, issued on 12 January 2099")
                .contains("Paid 20 January 2099, 10:14 (Europe/Paris)")
                .contains("Visit at the clinic 1 €65.00 €65.00")
                .contains("Total €65.00", "Paid by an insurer €10.00", "Paid by you €55.00");
    }

    @Test
    void withoutAnInsurerTheReceiptDoesNotMentionOne() {
        Receipt content = new Receipt(
                "2099-000001",
                LocalDate.of(2099, 1, 12),
                NINE,
                "EUR",
                List.of(new InvoiceLine("Visit at the clinic", 1, 6500, 6500)),
                6500,
                0,
                6500,
                PARIS);

        assertThat(textOf(TestPdf.of(DocumentType.RECEIPT, content)))
                .contains("Paid by you €65.00")
                .doesNotContain("insurer");
    }

    @Test
    void whatSomebodyTypedIsTextAndNeverPartOfThePage() {
        Prescription content =
                new Prescription(UUID.randomUUID(), "A drug", "<b>Twice</b> ${1+1} & more", 1, 1, 0, NINE, PARIS);

        assertThat(textOf(TestPdf.of(DocumentType.PRESCRIPTION, content)))
                .contains("How to take it <b>Twice</b> ${1+1} & more");
    }

    private static LabReport reportOf(List<Value> values) {
        return new LabReport(UUID.randomUUID(), "A panel", NINE, PARIS, values);
    }
}
