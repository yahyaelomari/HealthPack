package com.yahyaelomari.healthpack.lab.hl7;

import ca.uhn.hl7v2.AcknowledgmentCode;
import lombok.Getter;

/**
 * The message is HL7, but what it says can't go into the record. The laboratory gets the reason in the answer, so it
 * names orders and codes but never a value.
 */
@Getter
public class UnusableReportException extends RuntimeException {

    private final AcknowledgmentCode answer;

    private UnusableReportException(AcknowledgmentCode answer, String reason) {
        super(reason);
        this.answer = answer;
    }

    /** Something in it is wrong. The laboratory has to correct it before it sends it again. */
    public static UnusableReportException wrong(String reason) {
        return new UnusableReportException(AcknowledgmentCode.AE, reason);
    }

    /** It is a kind of message that HealthPack doesn't take. */
    public static UnusableReportException unsupported(String reason) {
        return new UnusableReportException(AcknowledgmentCode.AR, reason);
    }
}
