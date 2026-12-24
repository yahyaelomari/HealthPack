package com.yahyaelomari.healthpack.lab.hl7;

import static com.yahyaelomari.healthpack.lab.hl7.UnusableReportException.unsupported;
import static com.yahyaelomari.healthpack.lab.hl7.UnusableReportException.wrong;

import ca.uhn.hl7v2.AcknowledgmentCode;
import ca.uhn.hl7v2.DefaultHapiContext;
import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.HapiContext;
import ca.uhn.hl7v2.model.DataTypeException;
import ca.uhn.hl7v2.model.Message;
import ca.uhn.hl7v2.model.Segment;
import ca.uhn.hl7v2.model.v251.datatype.DTM;
import ca.uhn.hl7v2.model.v251.group.ORU_R01_OBSERVATION;
import ca.uhn.hl7v2.model.v251.group.ORU_R01_ORDER_OBSERVATION;
import ca.uhn.hl7v2.model.v251.group.ORU_R01_PATIENT_RESULT;
import ca.uhn.hl7v2.model.v251.message.ORU_R01;
import ca.uhn.hl7v2.model.v251.segment.MSH;
import ca.uhn.hl7v2.model.v251.segment.OBR;
import ca.uhn.hl7v2.model.v251.segment.OBX;
import ca.uhn.hl7v2.parser.CanonicalModelClassFactory;
import ca.uhn.hl7v2.parser.PipeParser;
import ca.uhn.hl7v2.validation.impl.ValidationContextFactory;
import com.yahyaelomari.healthpack.lab.domain.Flag;
import com.yahyaelomari.healthpack.lab.hl7.LabReport.ReportedOrder;
import com.yahyaelomari.healthpack.lab.hl7.LabReport.ReportedValue;
import jakarta.annotation.Nullable;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Reads and answers HL7 v2 messages with results (ORU^R01). docs/lab-results.md shows one and explains the fields. What
 * the message says about the patient besides the ID, such as the name, is never read.
 */
@Component
public class LabMessages {

    private static final String NUMBER = "[+-]?\\d{1,12}(?:\\.\\d{1,6})?";
    private static final Pattern PLAIN = Pattern.compile(NUMBER);
    private static final Pattern BETWEEN = Pattern.compile("(" + NUMBER + ")\\s*-\\s*(" + NUMBER + ")");
    private static final Pattern BELOW = Pattern.compile("<=?\\s*(" + NUMBER + ")");
    private static final Pattern ABOVE = Pattern.compile(">=?\\s*(" + NUMBER + ")");
    /** MSH-10 has room for 20 characters, so a whole UUID would not fit. */
    private static final int CONTROL_ID_LENGTH = 20;
    /** What the columns of received_message have room for. */
    private static final int LONGEST_KEY = 199;
    /** Two clocks are never quite the same. */
    private static final Duration CLOCKS_DIFFER = Duration.ofMinutes(5);

    private static final int NO_OFFSET = -99;
    private static final String EXPLICITLY_EMPTY = "\"\"";

    private final HapiContext hl7;
    private final ZoneId zone;
    private final Clock clock;

    /** @param zone where the laboratory is, for times without an offset */
    public LabMessages(@Value("${healthpack.lab.zone}") ZoneId zone, Clock clock) {
        this.zone = zone;
        this.clock = clock;
        // Laboratories send any version from 2.1 to 2.8. All are read as 2.5.1, which has the fields that matter here.
        // HAPI's own validation is off: what HealthPack needs is checked below, with better messages
        this.hl7 = new DefaultHapiContext(ValidationContextFactory.noValidation());
        this.hl7.setModelClassFactory(new CanonicalModelClassFactory("2.5.1"));
        // HAPI would count in a file in the working directory: two copies of this service would use the same IDs
        this.hl7.getParserConfiguration().setIdGenerator(LabMessages::newControlId);
    }

    @PreDestroy
    void close() throws IOException {
        hl7.close();
    }

    private static String newControlId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, CONTROL_ID_LENGTH);
    }

    /** @throws NotHl7Exception when it can't even be answered */
    public Message parse(String text) {
        try {
            // HL7 ends a line with a carriage return, and whoever types a message uses something else
            return new PipeParser(hl7).parse(text.strip().replaceAll("\\r?\\n", "\r"));
        } catch (HL7Exception e) {
            // Without the cause: it quotes the message, and a message is about a patient
            throw new NotHl7Exception();
        }
    }

    /** @throws UnusableReportException when it can't go into the record */
    public LabReport read(Message message) {
        if (!(message instanceof ORU_R01 results)) {
            throw unsupported("Only ORU^R01 messages are accepted");
        }
        try {
            MSH header = results.getMSH();
            once(header, "", 3, 4, 10);
            // T is for training and D for looking for a mistake: invented values, which nobody may be treated for
            String purpose = header.getProcessingID().getProcessingID().getValue();
            if (!isEmpty(purpose) && !"P".equals(purpose)) {
                throw unsupported("Only messages about real patients are accepted (MSH-11 = P)");
            }
            String application = fitting(header.getSendingApplication().encode(), LONGEST_KEY, "MSH-3 (application)");
            String facility = fitting(header.getSendingFacility().encode(), LONGEST_KEY, "MSH-4 (facility)");
            String controlId = required(header.getMessageControlID().getValue(), LONGEST_KEY, "MSH-10 (control ID)");
            List<ReportedOrder> orders = ordersIn(results);
            if (orders.isEmpty()) {
                throw wrong("The message has no results");
            }
            requireNothingElse(message, orders);
            return new LabReport(application, facility, controlId, orders);
        } catch (HL7Exception e) {
            throw wrong("The message has a field that can't be read");
        }
    }

    private List<ReportedOrder> ordersIn(ORU_R01 results) throws HL7Exception {
        List<ReportedOrder> orders = new ArrayList<>();
        Set<UUID> ids = new HashSet<>();
        for (ORU_R01_PATIENT_RESULT patient : results.getPATIENT_RESULTAll()) {
            UUID patientId = id(
                    patient.getPATIENT()
                            .getPID()
                            .getPatientIdentifierList(0)
                            .getIDNumber()
                            .getValue(),
                    "PID-3 (patient)");
            for (ORU_R01_ORDER_OBSERVATION order : patient.getORDER_OBSERVATIONAll()) {
                ReportedOrder reported = read(order, patientId);
                if (!ids.add(reported.orderId())) {
                    throw wrong("Order " + reported.orderId() + " is reported twice");
                }
                orders.add(reported);
            }
        }
        return orders;
    }

    /** After a line such as SPM, HAPI files a value where this reader never looks. Without a word it would be lost. */
    private static void requireNothingElse(Message message, List<ReportedOrder> read) throws HL7Exception {
        long expected = read.size()
                + read.stream().mapToLong(order -> order.values().size()).sum();
        long there = message.encode()
                .lines()
                .filter(line -> line.startsWith("OBR") || line.startsWith("OBX"))
                .count();
        if (there != expected) {
            throw wrong("The message has an OBR or OBX that is not in its place");
        }
    }

    /** The message that tells the laboratory how it went. */
    public String answer(Message message, AcknowledgmentCode code, @Nullable String reason) {
        try {
            return message.generateACK(code, reason == null ? null : new HL7Exception(reason))
                    .encode();
        } catch (HL7Exception | IOException e) {
            throw new IllegalStateException("No answer to a lab message could be written", e);
        }
    }

    private ReportedOrder read(ORU_R01_ORDER_OBSERVATION order, UUID patientId) throws HL7Exception {
        OBR header = order.getOBR();
        UUID orderId = id(header.getPlacerOrderNumber().getEntityIdentifier().getValue(), "OBR-2 (order)");
        String where = "Order " + orderId + ": ";
        once(header, where, 2, 7, 25);
        if (!"F".equals(header.getResultStatus().getValue())) {
            throw unsupported(where + "only final results are accepted (OBR-25 = F)");
        }
        List<ReportedValue> values = new ArrayList<>();
        Set<String> codes = new HashSet<>();
        for (ORU_R01_OBSERVATION observation : order.getOBSERVATIONAll()) {
            ReportedValue value = read(observation.getOBX(), header, orderId);
            if (!codes.add(value.code())) {
                throw wrong(where + value.code() + " is reported twice");
            }
            values.add(value);
        }
        if (values.isEmpty()) {
            throw wrong("Order " + orderId + " has no values");
        }
        return new ReportedOrder(orderId, patientId, values);
    }

    private ReportedValue read(OBX result, OBR header, UUID orderId) throws HL7Exception {
        String code = required(result.getObservationIdentifier().getIdentifier().getValue(), 32, "OBX-3 (test)");
        String where = "Order " + orderId + ", test " + code + ": ";
        if (!"LN"
                .equals(result.getObservationIdentifier()
                        .getNameOfCodingSystem()
                        .getValue())) {
            throw wrong(where + "OBX-3 needs a LOINC code (LN)");
        }
        once(result, where, 2, 3, 5, 6, 7, 8, 11, 14);
        String status = result.getObservationResultStatus().getValue();
        // Without one, OBR-25 speaks for the whole order
        if (!isEmpty(status) && !"F".equals(status)) {
            throw unsupported(where + "only final values are accepted (OBX-11 = F)");
        }
        if (!"NM".equals(result.getValueType().getValue())) {
            throw unsupported(where + "only numbers are accepted (OBX-2 = NM)");
        }
        // The whole field: getValue() would make 4.1 of 4.1^6.9
        String number = result.getObservationValue(0).encode();
        if (!PLAIN.matcher(number).matches()) {
            throw wrong(where + "OBX-5 is not a number");
        }
        String unit = required(result.getUnits().getIdentifier().getValue(), 32, "OBX-6 (unit)");
        String range = result.getReferencesRange().getValue();
        BigDecimal low = limit(range, ABOVE, BETWEEN, 1);
        BigDecimal high = limit(range, BELOW, BETWEEN, 2);
        if (low != null && high != null && low.compareTo(high) > 0) {
            throw wrong(where + "the reference range in OBX-7 ends before it starts");
        }
        Instant measuredAt = time(result.getDateTimeOfTheObservation().getTime(), where);
        if (measuredAt == null) {
            measuredAt = time(header.getObservationDateTime().getTime(), where);
        }
        if (measuredAt == null) {
            throw wrong(where + "no time in OBX-14 or OBR-7");
        }
        return new ReportedValue(code, new BigDecimal(number), unit, low, high, flag(result, where), measuredAt);
    }

    /** A range can also be a text, such as "see comment". Then there is no limit. */
    @Nullable
    private static BigDecimal limit(@Nullable String range, Pattern open, Pattern between, int side) {
        if (range == null) {
            return null;
        }
        Matcher both = between.matcher(range.strip());
        if (both.matches()) {
            return new BigDecimal(both.group(side));
        }
        Matcher one = open.matcher(range.strip());
        return one.matches() ? new BigDecimal(one.group(1)) : null;
    }

    /** A flag that isn't understood could be a warning, so it is never ignored. */
    @Nullable
    private static Flag flag(OBX result, String where) {
        String flag = result.getAbnormalFlags(0).getValue();
        if (isEmpty(flag)) {
            return null;
        }
        return switch (flag) {
            case "N" -> Flag.NORMAL;
            case "L" -> Flag.LOW;
            case "H" -> Flag.HIGH;
            case "LL" -> Flag.CRITICAL_LOW;
            case "HH" -> Flag.CRITICAL_HIGH;
            default -> throw wrong(where + "OBX-8 has to be N, L, H, LL or HH");
        };
    }

    @Nullable
    private Instant time(DTM time, String where) {
        if (time.getValue() == null) {
            return null;
        }
        try {
            LocalDateTime local = LocalDateTime.of(
                    time.getYear(), time.getMonth(), time.getDay(), time.getHour(), time.getMinute(), time.getSecond());
            int offset = time.getGMTOffset();
            ZoneId there = offset == NO_OFFSET ? zone : ZoneOffset.ofHoursMinutes(offset / 100, offset % 100);
            Instant measuredAt = local.atZone(there).toInstant();
            // It would be the patient's latest value until that day, and hide every newer one
            if (measuredAt.isAfter(clock.instant().plus(CLOCKS_DIFFER))) {
                throw wrong(where + "the time is in the future");
            }
            return measuredAt;
        } catch (DateTimeException | DataTypeException e) {
            throw wrong(where + "the time can't be read");
        }
    }

    /** HAPI keeps a second value of any field, and whoever asks for the first one never hears of it. */
    private static void once(Segment segment, String where, int... fields) throws HL7Exception {
        for (int field : fields) {
            if (segment.getField(field).length > 1) {
                throw wrong(where + segment.getName() + "-" + field + " has more than one value");
            }
        }
    }

    private static UUID id(@Nullable String value, String field) {
        try {
            return UUID.fromString(required(value, 36, field));
        } catch (IllegalArgumentException e) {
            throw wrong(field + " is not one of our IDs");
        }
    }

    private static String required(@Nullable String value, int longest, String field) {
        if (isEmpty(value)) {
            throw wrong(field + " is missing");
        }
        return fitting(value, longest, field);
    }

    private static boolean isEmpty(@Nullable String value) {
        return value == null || value.isBlank() || value.equals(EXPLICITLY_EMPTY);
    }

    private static String fitting(String value, int longest, String field) {
        if (value.length() > longest) {
            throw wrong(field + " is longer than " + longest + " characters");
        }
        return value;
    }
}
