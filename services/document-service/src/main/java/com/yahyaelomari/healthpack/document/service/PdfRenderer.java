package com.yahyaelomari.healthpack.document.service;

import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.outputdevice.helper.ExternalResourceControlPriority;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder.PdfAConformance;
import com.yahyaelomari.healthpack.document.config.ClinicProperties;
import com.yahyaelomari.healthpack.document.domain.DocumentContent;
import com.yahyaelomari.healthpack.document.domain.DocumentType;
import com.yahyaelomari.healthpack.document.domain.PatientName;
import jakarta.annotation.Nullable;
import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.Locale;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.Context;

/**
 * Turns a template into a PDF/A-2a file: the fonts and colours are inside it, so it looks the same in
 * thirty years, and its headings and tables are marked, so a screen reader can read it aloud.
 */
@Service
@RequiredArgsConstructor
public class PdfRenderer {

    private static final String FONT = "Liberation Sans";
    private static final int NORMAL = 400;
    private static final int BOLD = 700;

    /**
     * What XML can't hold, and the page is read as XML. Word, for example, puts such a character on the clipboard for a
     * line break, and one in a dosage would mean that this document can never be made.
     */
    private static final Pattern NOT_IN_XML =
            Pattern.compile("[^\\t\\n\\r\\x{20}-\\x{D7FF}\\x{E000}-\\x{FFFD}\\x{10000}-\\x{10FFFF}]");

    private final ITemplateEngine templates;
    private final ClinicProperties clinic;
    private final Clock clock;

    /** @param practitioner the name of who ordered or prescribed what is in it, if the content only has their ID */
    public byte[] render(
            DocumentType type, PatientName patient, @Nullable String practitioner, DocumentContent content) {
        Context model = new Context(Locale.ENGLISH);
        model.setVariable("clinic", clinic);
        model.setVariable("patient", patient);
        model.setVariable("practitioner", practitioner);
        model.setVariable("content", content);
        model.setVariable("issuedAt", clock.instant());
        String page = templates.process("pdf/" + type.getTemplate(), model);
        return toPdf(NOT_IN_XML.matcher(page).replaceAll(" "));
    }

    /** Whatever the page asks for from elsewhere is refused, so no text in it can make this service fetch an address. */
    byte[] toPdf(String html) {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        PdfRendererBuilder builder = new PdfRendererBuilder()
                .usePdfAConformance(PdfAConformance.PDFA_2_A)
                .usePdfUaAccessibility(true)
                .useColorProfile(ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData())
                .withProducer("HealthPack")
                .toStream(pdf);
        builder.useFont(() -> font("LiberationSans-Regular.ttf"), FONT, NORMAL, FontStyle.NORMAL, true);
        builder.useFont(() -> font("LiberationSans-Bold.ttf"), FONT, BOLD, FontStyle.NORMAL, true);
        builder.useExternalResourceAccessControl(
                (address, kind) -> false, ExternalResourceControlPriority.RUN_BEFORE_RESOLVING_URI);
        builder.withHtmlContent(html, null);
        try {
            builder.run();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return pdf.toByteArray();
    }

    private static InputStream font(String file) {
        try {
            return new ClassPathResource("fonts/" + file).getInputStream();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
