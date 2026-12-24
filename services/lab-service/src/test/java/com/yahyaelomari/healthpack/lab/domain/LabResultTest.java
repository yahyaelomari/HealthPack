package com.yahyaelomari.healthpack.lab.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** How a value is judged: by its reference range, by our critical limits, and by what the laboratory says. */
class LabResultTest {

    private static final CriticalLimit POTASSIUM =
            new CriticalLimit("2823-3", "mmol/L", new BigDecimal("2.5"), new BigDecimal("6.2"));

    @ParameterizedTest
    @CsvSource({
        "4.1,  NORMAL",
        "3.5,  NORMAL",
        "3.49, LOW",
        "5.1,  NORMAL",
        "5.11, HIGH",
        "2.5,  LOW",
        "2.4,  CRITICAL_LOW",
        "6.2,  HIGH",
        "6.3,  CRITICAL_HIGH"
    })
    void theLimitsThemselvesAreStillInside(BigDecimal value, Flag expected) {
        assertThat(judge(value, "3.5", "5.1", POTASSIUM, null)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0}, the laboratory says {1}: {2}")
    @CsvSource({
        "4.1, ,              NORMAL",
        "4.1, HIGH,          HIGH",
        "4.1, CRITICAL_HIGH, CRITICAL_HIGH",
        "5.5, NORMAL,        HIGH",
        "6.5, HIGH,          CRITICAL_HIGH",
        "6.5, NORMAL,        CRITICAL_HIGH"
    })
    void whoeverSeesTheBiggerProblemWins(BigDecimal value, Flag laboratory, Flag expected) {
        assertThat(judge(value, "3.5", "5.1", POTASSIUM, laboratory)).isEqualTo(expected);
    }

    @Test
    void withoutAnyLimitNobodyCanSay() {
        BigDecimal value = new BigDecimal("4.1");

        assertThat(judge(value, null, null, null, null)).isNull();
        assertThat(judge(value, null, null, null, Flag.LOW)).isEqualTo(Flag.LOW);
    }

    @Test
    void insideTheCriticalLimitsIsNotYetNormal() {
        assertThat(judge(new BigDecimal("6"), null, null, POTASSIUM, null)).isNull();
        assertThat(judge(new BigDecimal("7"), null, null, POTASSIUM, null)).isEqualTo(Flag.CRITICAL_HIGH);
    }

    @Test
    void aRangeCanBeOpenOnOneSide() {
        assertThat(judge(new BigDecimal("90"), null, "100", null, null)).isEqualTo(Flag.NORMAL);
        assertThat(judge(new BigDecimal("101"), null, "100", null, null)).isEqualTo(Flag.HIGH);
        assertThat(judge(new BigDecimal("39"), "40", null, null, null)).isEqualTo(Flag.LOW);
    }

    private static Flag judge(BigDecimal value, String low, String high, CriticalLimit limit, Flag laboratory) {
        return LabResult.judge(value, number(low), number(high), limit, laboratory);
    }

    private static BigDecimal number(String text) {
        return text == null ? null : new BigDecimal(text);
    }
}
