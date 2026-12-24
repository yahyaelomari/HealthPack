package com.yahyaelomari.healthpack.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import com.yahyaelomari.healthpack.document.support.PdfA;
import com.yahyaelomari.healthpack.document.support.TestPdf;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PdfRendererTest {

    @Test
    void theConfirmationSaysWhoWhenAndWithWhomInTheClinicsTime() throws IOException {
        String text = textOf(TestPdf.confirmationFor("Pat Jones"));

        assertThat(text)
                .contains("HealthPack Clinic", "1 Example Street, 75000 Paris · +33 1 00 00 00 00")
                .contains("Patient Pat Jones", "Patient number P-2026-000001")
                .contains("Date Monday 5 January 2099", "Time 10:00 to 10:30 (Europe/Paris)", "With Dr. Jamie Doe")
                .contains("Issued on 1 January 2099, 09:15", "Page 1 of 1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Pat Jones", "Zoë Müller-Łukasz", "Αλέξης Παπαδόπουλος", "Анна Каренина"})
    void theFileKeepsTheArchivalStandardWhateverTheName(String name) throws IOException {
        byte[] pdf = TestPdf.confirmationFor(name);

        assertThat(PdfA.violations(pdf)).isEmpty();
        assertThat(textOf(pdf)).contains(name);
    }

    @Test
    void theValidatorDoesFindAFileThatBreaksTheStandard() throws IOException {
        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            document.save(plain);
        }

        assertThat(PdfA.violations(plain.toByteArray())).isNotEmpty();
    }

    @Test
    void aNameIsTextAndNeverPartOfThePage() throws IOException {
        assertThat(textOf(TestPdf.confirmationFor("<b>Pat</b> & co"))).contains("Patient <b>Pat</b> & co");
    }

    /** Such as the line break that Word puts on the clipboard. Trying again would never help, so no document came. */
    @ParameterizedTest
    @ValueSource(strings = {"\u000B", "\u0002", "\u001F", "\uFFFE"})
    void aCharacterThatNoPageCanHoldBecomesASpace(String character) throws IOException {
        assertThat(textOf(TestPdf.confirmationFor("Pat" + character + "Jones"))).contains("Patient Pat Jones");
    }

    @Test
    void nothingIsFetchedFromAnotherAddress() throws IOException {
        AtomicInteger requests = new AtomicInteger();
        HttpServer elsewhere = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        elsewhere.createContext("/", exchange -> {
            requests.incrementAndGet();
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        elsewhere.start();
        try {
            String address = "http://localhost:" + elsewhere.getAddress().getPort();
            TestPdf.renderer().toPdf("""
                    <html lang="en"><head><title>t</title><link rel="stylesheet" href="%1$s/style.css"/></head>
                    <body style="font-family: 'Liberation Sans'"><img alt="" src="%1$s/a.png"/>
                    <img alt="" src="file:///etc/hostname"/></body></html>""".formatted(address));
        } finally {
            elsewhere.stop(0);
        }

        assertThat(requests).hasValue(0);
    }

    private static String textOf(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document);
        }
    }
}
