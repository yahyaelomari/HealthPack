package com.yahyaelomari.healthpack.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import com.yahyaelomari.healthpack.document.config.ClinicProperties;
import com.yahyaelomari.healthpack.document.domain.AppointmentConfirmation;
import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.PatientName;
import com.yahyaelomari.healthpack.document.support.PdfA;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

class PdfRendererTest {

    private static final AppointmentConfirmation CONTENT = new AppointmentConfirmation(
            "Dr. Jamie Doe",
            Instant.parse("2099-01-05T09:00:00Z"),
            Instant.parse("2099-01-05T09:30:00Z"),
            ZoneId.of("Europe/Paris"));

    private PdfRenderer renderer;

    @BeforeEach
    void createRenderer() {
        ClassLoaderTemplateResolver files = new ClassLoaderTemplateResolver();
        files.setPrefix("templates/");
        files.setSuffix(".html");
        files.setCharacterEncoding("UTF-8");
        SpringTemplateEngine templates = new SpringTemplateEngine();
        templates.setTemplateResolver(files);
        renderer = new PdfRenderer(
                templates,
                new ClinicProperties("HealthPack Clinic", "1 Example Street, 75000 Paris", "+33 1 00 00 00 00"),
                Clock.fixed(Instant.parse("2099-01-01T08:15:00Z"), ZoneOffset.UTC));
    }

    @Test
    void theConfirmationSaysWhoWhenAndWithWhomInTheClinicsTime() throws IOException {
        String text = textOf(confirmationFor("Pat Jones"));

        assertThat(text)
                .contains("HealthPack Clinic", "1 Example Street, 75000 Paris · +33 1 00 00 00 00")
                .contains("Patient Pat Jones", "Patient number P-2026-000001")
                .contains("Date Monday 5 January 2099", "Time 10:00 to 10:30 (Europe/Paris)", "With Dr. Jamie Doe")
                .contains("Issued on 1 January 2099, 09:15", "Page 1 of 1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Pat Jones", "Zoë Müller-Łukasz", "Αλέξης Παπαδόπουλος", "Анна Каренина"})
    void theFileKeepsTheArchivalStandardWhateverTheName(String name) throws IOException {
        byte[] pdf = confirmationFor(name);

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
        assertThat(textOf(confirmationFor("<b>Pat</b> & co"))).contains("Patient <b>Pat</b> & co");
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
            renderer.toPdf("""
                    <html lang="en"><head><title>t</title><link rel="stylesheet" href="%1$s/style.css"/></head>
                    <body style="font-family: 'Liberation Sans'"><img alt="" src="%1$s/a.png"/>
                    <img alt="" src="file:///etc/hostname"/></body></html>""".formatted(address));
        } finally {
            elsewhere.stop(0);
        }

        assertThat(requests).hasValue(0);
    }

    private byte[] confirmationFor(String name) {
        return renderer.render(DocumentType.APPOINTMENT_CONFIRMATION, new PatientName(name, "P-2026-000001"), CONTENT);
    }

    private static String textOf(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document);
        }
    }
}
