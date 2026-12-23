package com.yahyaelomari.healthpack.document.support;

import com.yahyaelomari.healthpack.document.config.ClinicProperties;
import com.yahyaelomari.healthpack.document.domain.AppointmentConfirmation;
import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.PatientName;
import com.yahyaelomari.healthpack.document.service.PdfRenderer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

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
                        new AppointmentConfirmation(
                                "Dr. Jamie Doe",
                                Instant.parse("2099-01-05T09:00:00Z"),
                                Instant.parse("2099-01-05T09:30:00Z"),
                                ZoneId.of("Europe/Paris")));
    }
}
