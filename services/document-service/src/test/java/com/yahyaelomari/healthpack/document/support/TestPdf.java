package com.yahyaelomari.healthpack.document.support;

import com.yahyaelomari.healthpack.document.config.ClinicProperties;
import com.yahyaelomari.healthpack.document.domain.AppointmentConfirmation;
import com.yahyaelomari.healthpack.document.domain.DocumentContent;
import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.LabReport;
import com.yahyaelomari.healthpack.document.domain.PatientName;
import com.yahyaelomari.healthpack.document.service.PdfRenderer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.core.io.ClassPathResource;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The renderer with the real templates, without the rest of the service. */
public final class TestPdf {

    private TestPdf() {}

    public static PdfRenderer renderer() {
        ClassLoaderTemplateResolver files = new ClassLoaderTemplateResolver();
        files.setPrefix("templates/");
        files.setSuffix(".html");
        files.setCharacterEncoding("UTF-8");
        SpringTemplateEngine templates = new SpringTemplateEngine();
        templates.setTemplateResolver(files);
        return new PdfRenderer(
                templates,
                new ClinicProperties("HealthPack Clinic", "1 Example Street, 75000 Paris", "+33 1 00 00 00 00"),
                Clock.fixed(Instant.parse("2099-01-01T08:15:00Z"), ZoneOffset.UTC));
    }

    public static byte[] confirmation() {
        return confirmationFor("Pat Jones");
    }

    public static byte[] confirmationFor(String name) {
        return renderer()
                .render(
                        DocumentType.APPOINTMENT_CONFIRMATION,
                        new PatientName(name, "P-2026-000001"),
                        null,
                        new AppointmentConfirmation(
                                "Dr. Jamie Doe",
                                Instant.parse("2099-01-05T09:00:00Z"),
                                Instant.parse("2099-01-05T09:30:00Z"),
                                ZoneId.of("Europe/Paris")));
    }

    /** @param example a file in {@code messages/} of healthpack-proto, which the sender's test compares with too */
    public static byte[] of(String example) {
        try {
            JsonNode command = JsonMapper.shared()
                    .readTree(new ClassPathResource("messages/" + example).getInputStream());
            DocumentType type =
                    DocumentType.valueOf(command.get("type").asString());
            return of(type, JsonMapper.shared().treeToValue(command.get("content"), type.getContentType()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** With 60 values, which need more than one page. */
    public static byte[] longLabReport() {
        Instant measuredAt = Instant.parse("2099-01-12T08:30:00Z");
        List<LabReport.Value> values = IntStream.rangeClosed(1, 60)
                .mapToObj(number -> new LabReport.Value(
                        "Value " + number, "1", "g/L", "1 to 2", LabReport.Flag.NORMAL, measuredAt))
                .toList();
        return of(
                DocumentType.LAB_REPORT,
                new LabReport(UUID.randomUUID(), "A panel", measuredAt, ZoneId.of("Europe/Paris"), values));
    }

    public static byte[] of(DocumentType type, DocumentContent content) {
        return renderer().render(type, new PatientName("Pat Jones", "P-2026-000001"), "Dr. Jamie Doe", content);
    }

    public static String textOf(byte[] pdf) {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
