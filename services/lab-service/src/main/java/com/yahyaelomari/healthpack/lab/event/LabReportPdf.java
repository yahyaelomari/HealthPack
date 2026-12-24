package com.yahyaelomari.healthpack.lab.event;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.yahyaelomari.healthpack.common.outbox.Outbox;
import com.yahyaelomari.healthpack.lab.domain.LabOrder;
import com.yahyaelomari.healthpack.lab.domain.LabResult;
import jakarta.annotation.Nullable;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Has document-service make the report that the patient keeps. It goes through the outbox, so call it in the transaction
 * that saves the results.
 */
@Component
public class LabReportPdf {

    static final String QUEUE = "pdf.render";

    private final Outbox outbox;
    private final Clock clock;
    private final ZoneId zone;

    /** @param zone the clinic's, to show the times in */
    public LabReportPdf(Outbox outbox, Clock clock, @Value("${healthpack.lab.zone}") ZoneId zone) {
        this.outbox = outbox;
        this.clock = clock;
        this.zone = zone;
    }

    public void request(LabOrder order, List<LabResult> results) {
        Content content = new Content(
                order.getPractitionerId(),
                order.getDisplay(),
                clock.instant(),
                zone.getId(),
                results.stream().map(LabReportPdf::measured).toList());
        outbox.add(
                QUEUE,
                "lab-report",
                new RenderLabReport("lab-report:" + order.getId(), "LAB_REPORT", order.getPatientId(), content));
    }

    private static Measured measured(LabResult result) {
        return new Measured(
                result.getDisplay(),
                // With all its zeros: 4.10 was measured more exactly than 4.1
                result.getValue().toPlainString(),
                result.getUnit(),
                rangeInWords(result.getReferenceLow(), result.getReferenceHigh()),
                result.getFlag() == null ? null : result.getFlag().name(),
                result.getMeasuredAt());
    }

    /** In the same words as the web app. */
    @Nullable
    private static String rangeInWords(@Nullable BigDecimal low, @Nullable BigDecimal high) {
        if (low != null && high != null) {
            return low.toPlainString() + " to " + high.toPlainString();
        }
        if (high != null) {
            return "up to " + high.toPlainString();
        }
        return low == null ? null : "from " + low.toPlainString();
    }

    /**
     * As in healthpack-proto, {@code messages/pdf-render-lab-report.json}, which document-service reads in its test too.
     */
    private record RenderLabReport(String idempotencyKey, String type, UUID patientId, Content content) {}

    private record Content(
            UUID practitionerId, String test, Instant reportedAt, String timeZone, List<Measured> values) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record Measured(
            String name,
            String value,
            String unit,
            @Nullable String normal,
            @Nullable String flag,
            Instant measuredAt) {}
}
