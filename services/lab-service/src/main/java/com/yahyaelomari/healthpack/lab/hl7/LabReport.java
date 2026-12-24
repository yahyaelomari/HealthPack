package com.yahyaelomari.healthpack.lab.hl7;

import com.yahyaelomari.healthpack.lab.domain.Flag;
import jakarta.annotation.Nullable;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What a laboratory reports in one message.
 *
 * @param controlId the number that the laboratory gave the message
 */
public record LabReport(String controlId, List<ReportedOrder> orders) {

    /** @param patientId whose blood it was, according to the laboratory */
    public record ReportedOrder(UUID orderId, UUID patientId, List<ReportedValue> values) {}

    /**
     * @param code LOINC
     * @param low the lowest normal value, or null when there is none
     * @param high the highest normal value, or null when there is none
     * @param flag what the laboratory thinks of the value, or null when it doesn't say
     */
    public record ReportedValue(
            String code,
            BigDecimal value,
            String unit,
            @Nullable BigDecimal low,
            @Nullable BigDecimal high,
            @Nullable Flag flag,
            Instant measuredAt) {}
}
