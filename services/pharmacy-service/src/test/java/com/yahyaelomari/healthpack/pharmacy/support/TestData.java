package com.yahyaelomari.healthpack.pharmacy.support;

import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.pharmacy.domain.Interaction;
import com.yahyaelomari.healthpack.pharmacy.domain.Prescription;
import com.yahyaelomari.healthpack.pharmacy.domain.Severity;
import java.time.Instant;
import java.util.UUID;

/** Drugs as terminology-service knows them, and prescriptions for them. */
public final class TestData {

    public static final CodedConcept NITROGLYCERIN =
            new CodedConcept("198039", "nitroglycerin 0.4 MG Sublingual Tablet", null);
    public static final CodedConcept SILDENAFIL = new CodedConcept("312950", "sildenafil 50 MG Oral Tablet", null);
    public static final CodedConcept WARFARIN = new CodedConcept("855332", "warfarin sodium 5 MG Oral Tablet", null);

    /** What the new drug, sildenafil, and the other one do to each other. */
    public static final Interaction NEVER_TOGETHER = new Interaction(
            Severity.CONTRAINDICATED,
            "Blood pressure can drop to a life-threatening level.",
            "sildenafil",
            NITROGLYCERIN.code(),
            "nitroglycerin");

    private TestData() {}

    /** Each time lasts 30 days. */
    public static Prescription prescription(UUID patientId, CodedConcept drug, int refills) {
        return prescription(patientId, drug, refills, 30);
    }

    public static Prescription prescription(UUID patientId, CodedConcept drug, int refills, int daysSupply) {
        return Prescription.builder()
                .encounterId(UUID.randomUUID())
                .patientId(patientId)
                .practitionerId(UUID.randomUUID())
                .code(drug.code())
                .display(drug.display())
                .dosage("1 tablet each evening")
                .quantity(30)
                .daysSupply(daysSupply)
                .refills(refills)
                .issuedAt(Instant.parse("2099-01-11T14:20:00Z"))
                .build();
    }
}
