package com.yahyaelomari.healthpack.lab.hl7;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ca.uhn.hl7v2.AcknowledgmentCode;
import ca.uhn.hl7v2.model.Message;
import com.yahyaelomari.healthpack.lab.domain.Flag;
import com.yahyaelomari.healthpack.lab.hl7.LabReport.ReportedOrder;
import com.yahyaelomari.healthpack.lab.hl7.LabReport.ReportedValue;
import com.yahyaelomari.healthpack.lab.support.Messages;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class LabMessagesTest {

    private static final UUID PATIENT = UUID.randomUUID();
    private static final UUID ORDER = UUID.randomUUID();
    private static final String MESSAGE = Messages.results("MSG-1", PATIENT, ORDER);

    private static final Instant NOW = Instant.parse("2026-08-01T10:00:00Z");

    private final LabMessages messages = new LabMessages(ZoneId.of("Europe/Paris"), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void everythingThatMattersIsRead() {
        LabReport report = read(MESSAGE);

        assertThat(report.controlId()).isEqualTo("MSG-1");
        assertThat(report.orders()).singleElement().satisfies(order -> {
            assertThat(order.orderId()).isEqualTo(ORDER);
            assertThat(order.patientId()).isEqualTo(PATIENT);
            assertThat(order.values())
                    .containsExactly(
                            new ReportedValue(
                                    "2823-3",
                                    new BigDecimal("4.1"),
                                    "mmol/L",
                                    new BigDecimal("3.5"),
                                    new BigDecimal("5.1"),
                                    Flag.NORMAL,
                                    Instant.parse("2026-01-12T08:50:00Z")),
                            // Without a time of its own it has the one of the order
                            new ReportedValue(
                                    "2345-7",
                                    new BigDecimal("104"),
                                    "mg/dL",
                                    null,
                                    new BigDecimal("100"),
                                    Flag.HIGH,
                                    Instant.parse("2026-01-12T08:30:00Z")));
        });
    }

    @Test
    void severalOrdersFitInOneMessage() {
        UUID second = UUID.randomUUID();

        LabReport report = read(MESSAGE + """
                OBR|2|%s|A-4712|4548-4^Hemoglobin A1c^LN|||20260112093000+0100|||||||||||||||20260112101500+0100|||F
                OBX|1|NM|4548-4^Hemoglobin A1c^LN||5.4|%%|<5.7|N|||F""".formatted(second));

        assertThat(report.orders()).extracting(ReportedOrder::orderId).containsExactly(ORDER, second);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2.3", "2.4", "2.8"})
    void otherVersionsAreReadTheSameWay(String version) {
        assertThat(read(MESSAGE.replace("|2.5.1", "|" + version)).orders()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({
        "3.5-5.1,   3.5,  5.1",
        "3.5 - 5.1, 3.5,  5.1",
        "-2.0-2.0,  -2.0, 2.0",
        "<5.7,      ,     5.7",
        "<=200,     ,     200",
        ">40,       40,   ",
        ">=60,      60,   ",
        "see note,  ,     ",
        "'',        ,     "
    })
    void aReferenceRangeCanBeOpenOrMissing(String range, BigDecimal low, BigDecimal high) {
        ReportedValue potassium = read(MESSAGE.replace("3.5-5.1", range))
                .orders()
                .getFirst()
                .values()
                .getFirst();

        assertThat(potassium.low()).isEqualTo(low);
        assertThat(potassium.high()).isEqualTo(high);
    }

    @ParameterizedTest
    @CsvSource({"N, NORMAL", "L, LOW", "H, HIGH", "LL, CRITICAL_LOW", "HH, CRITICAL_HIGH", "'',", "'\"\"',"})
    void theLaboratoryCanSayWhatItThinks(String flag, Flag expected) {
        ReportedValue potassium = read(MESSAGE.replace("|N|||F", "|" + flag + "|||F"))
                .orders()
                .getFirst()
                .values()
                .getFirst();

        assertThat(potassium.flag()).isEqualTo(expected);
    }

    @Test
    void aTimeWithoutAnOffsetIsTheTimeOfTheLaboratory() {
        ReportedValue potassium = read(MESSAGE.replace("20260112095000+0100", "20260712095000"))
                .orders()
                .getFirst()
                .values()
                .getFirst();

        assertThat(potassium.measuredAt()).isEqualTo("2026-07-12T07:50:00Z");
    }

    @Test
    void aClockThatIsAFewMinutesFastIsNoMistake() {
        String fiveMinutesAhead = MESSAGE.replace("20260112095000+0100", "20260801100500+0000");

        assertThat(read(fiveMinutesAhead)
                        .orders()
                        .getFirst()
                        .values()
                        .getFirst()
                        .measuredAt())
                .isEqualTo("2026-08-01T10:05:00Z");
        assertThatThrownBy(() -> read(fiveMinutesAhead.replace("100500", "100501")))
                .hasMessageContaining("the time is in the future");
    }

    @Test
    void aMessageSaysWhichComputerSentIt() {
        assertThat(read(MESSAGE))
                .extracting(LabReport::application, LabReport::facility)
                .containsExactly("LIS", "CITYLAB");
        assertThat(read(MESSAGE.replace("|LIS|CITYLAB|", "|LIS^1.2.3^ISO||")))
                .extracting(LabReport::application, LabReport::facility)
                .containsExactly("LIS^1.2.3^ISO", "");
        assertThatThrownBy(() -> read(MESSAGE.replace("|LIS|", "|" + "x".repeat(200) + "|")))
                .hasMessage("MSH-3 (application) is longer than 199 characters");
    }

    @ParameterizedTest(name = "{2}")
    @CsvSource(delimiter = ';', textBlock = """
            |MSG-1|;                |""|;                  MSH-10
            4.1|mmol/L;             4,1|mmol/L;            OBX-5 is not a number
            4.1|mmol/L;             1E99999999|mmol/L;     OBX-5 is not a number
            4.1|mmol/L;             |mmol/L;               OBX-5 is not a number
            4.1|mmol/L;             4.1|;                  OBX-6 (unit) is missing
            3.5-5.1;                5.1-3.5;               ends before it starts
            Potassium^LN;           Potassium^L;           needs a LOINC code
            2345-7^Glucose;         2823-3^Glucose;        reported twice
            20260112095000+0100;    20261399;              the time can't be read
            |N|||F;                 |A|||F;                OBX-8 has to be
            4.1|mmol/L;             4.1^6.9|mmol/L;        OBX-5 is not a number
            4.1|mmol/L;             <4.1|mmol/L;           OBX-5 is not a number
            4.1|mmol/L;             4.1~6.9|mmol/L;        OBX-5 has more than one value
            |mmol/L|;               |mmol/L~mg/dL|;        OBX-6 has more than one value
            |3.5-5.1|;              |3.5-5.1~1-2|;         OBX-7 has more than one value
            |N|||F;                 |H~HH|||F;             OBX-8 has more than one value
            |N|||F;                 |N|||F~P;              OBX-11 has more than one value
            20260112095000+0100;    20260112~20260113;     OBX-14 has more than one value
            20260112093000+0100;    20260112~20260113;     OBR-7 has more than one value
            +0100|||F;              +0100|||F~P;           OBR-25 has more than one value
            |A-4711|;               ~2|A-4711|;            OBR-2 has more than one value
            |LIS|;                  |LIS~LIS2|;            MSH-3 has more than one value
            20260112095000+0100;    20620112095000+0100;   the time is in the future
            20260112093000+0100;    20620112093000+0100;   the time is in the future
            ^^^HEALTHPACK;          -X^^^HEALTHPACK;       PID-3 (patient)
            """)
    void whatIsWrongIsSaidWithoutTheValue(String right, String wrong, String reason) {
        assertThatThrownBy(() -> read(MESSAGE.replace(right, wrong)))
                .isInstanceOf(UnusableReportException.class)
                .hasMessageContaining(reason)
                .hasMessageNotContainingAny("4.1", "4,1", "104")
                .extracting("answer")
                .isEqualTo(AcknowledgmentCode.AE);
    }

    @ParameterizedTest(name = "{2}")
    @CsvSource(delimiter = ';', textBlock = """
            20260112101500+0100|||F;  20260112101500+0100|||P;  only final results
            OBX|1|NM;               OBX|1|TX;              only numbers
            ORU^R01^ORU_R01;        ADT^A01^ADT_A01;       Only ORU^R01
            |P|2.5.1;               |T|2.5.1;              Only messages about real patients
            |P|2.5.1;               |D|2.5.1;              Only messages about real patients
            """)
    void whatIsNotSupportedIsRejected(String right, String wrong, String reason) {
        assertThatThrownBy(() -> read(MESSAGE.replace(right, wrong)))
                .isInstanceOf(UnusableReportException.class)
                .hasMessageContaining(reason)
                .extracting("answer")
                .isEqualTo(AcknowledgmentCode.AR);
    }

    @ParameterizedTest
    @ValueSource(strings = {"P", "W", "D", "C", "X", "R", "f"})
    void aValueThatIsNotFinalIsRejected(String status) {
        assertThatThrownBy(() -> read(MESSAGE.replace("|N|||F", "|N|||" + status)))
                .isInstanceOf(UnusableReportException.class)
                .hasMessageContaining("test 2823-3: only final values")
                .extracting("answer")
                .isEqualTo(AcknowledgmentCode.AR);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "\"\""})
    void aValueWithoutAStatusIsAsFinalAsItsOrder(String status) {
        assertThat(read(MESSAGE.replace("|N|||F", "|N|||" + status))
                        .orders()
                        .getFirst()
                        .values())
                .hasSize(2);
    }

    @Test
    void anOrderCannotBeThereTwice() {
        String again = """
                OBR|2|%s|A-4711|4548-4^Hemoglobin A1c^LN|||20260112093000+0100|||||||||||||||20260112101500+0100|||F
                OBX|1|NM|4548-4^Hemoglobin A1c^LN||5.4|%%|<5.7|N|||F""".formatted(ORDER);

        assertThatThrownBy(() -> read(MESSAGE + again))
                .hasMessageContaining("Order " + ORDER + " is reported twice")
                .extracting("answer")
                .isEqualTo(AcknowledgmentCode.AE);
    }

    /** Behind one of these lines a value no longer belongs to the order, and the parser puts it aside without a word. */
    @ParameterizedTest
    @ValueSource(strings = {"SPM|1", "FT1|1", "CTI|1", "DSC|1"})
    void aValueInAPlaceWhereNobodyLooksIsNotLost(String line) {
        assertThatThrownBy(() -> read(MESSAGE.replace("OBX|2", line + "\nOBX|2")))
                .hasMessageContaining("OBR or OBX that is not in its place")
                .extracting("answer")
                .isEqualTo(AcknowledgmentCode.AE);
        assertThat(read(MESSAGE + line).orders()).hasSize(1);
    }

    @Test
    void anOrderWithoutValuesIsRefused() {
        String header = MESSAGE.substring(0, MESSAGE.indexOf("OBX|1"));

        assertThatThrownBy(() -> read(header)).hasMessageContaining("has no values");
        assertThatThrownBy(() -> read(header.substring(0, header.indexOf("PID"))))
                .isInstanceOf(UnusableReportException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"hello", "", "{\"hl7\": false}", "PID|1||x"})
    void somethingElseIsNoMessage(String text) {
        assertThatThrownBy(() -> messages.parse(text))
                .isInstanceOf(NotHl7Exception.class)
                .hasNoCause();
    }

    @Test
    void theAnswerNamesTheMessageAndTheReason() {
        Message message = messages.parse(MESSAGE);

        assertThat(messages.answer(message, AcknowledgmentCode.AA, null))
                .contains("MSA|AA|MSG-1", "ACK^R01", "LAB-SERVICE|HEALTHPACK|LIS|CITYLAB")
                .doesNotContain("ERR|");
        assertThat(messages.answer(message, AcknowledgmentCode.AE, "Order 7 doesn't exist"))
                .contains("MSA|AE|MSG-1", "Order 7 doesn't exist")
                .doesNotContain("Jones");
    }

    private LabReport read(String text) {
        return messages.read(messages.parse(text));
    }

    @Test
    void everyAnswerHasAnIdOfItsOwnThatFitsTheField() {
        String first = controlId(messages.answer(messages.parse(MESSAGE), AcknowledgmentCode.AA, null));
        String second = controlId(messages.answer(messages.parse(MESSAGE), AcknowledgmentCode.AA, null));

        assertThat(first).matches("[0-9a-f]{20}").isNotEqualTo(second);
        assertThat(Path.of("id_file")).doesNotExist(); // where HAPI counts unless it is told not to
    }

    private static String controlId(String answer) {
        return answer.split("\\|")[9];
    }
}
