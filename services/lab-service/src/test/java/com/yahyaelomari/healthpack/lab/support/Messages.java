package com.yahyaelomari.healthpack.lab.support;

import java.util.UUID;

/** Messages as a laboratory sends them. */
public final class Messages {

    private Messages() {}

    /** A potassium and a glucose, measured for one order. */
    public static String results(String controlId, UUID patient, UUID order) {
        return """
                MSH|^~\\&|LIS|CITYLAB|LAB-SERVICE|HEALTHPACK|20260112101500+0100||ORU^R01^ORU_R01|%s|P|2.5.1
                PID|1||%s^^^HEALTHPACK||Jones^Pat||19850102|F
                OBR|1|%s|A-4711|24321-2^Basic metabolic 2000 panel^LN|||20260112093000+0100|||||||||||||||20260112101500+0100|||F
                OBX|1|NM|2823-3^Potassium^LN||4.1|mmol/L|3.5-5.1|N|||F|||20260112095000+0100
                OBX|2|NM|2345-7^Glucose^LN||104|mg/dL|<100|H|||F
                """.formatted(controlId, patient, order);
    }
}
