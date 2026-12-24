package com.yahyaelomari.healthpack.billing.mapper;

import com.yahyaelomari.healthpack.billing.domain.Claim;
import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.domain.InvoiceLine;
import com.yahyaelomari.healthpack.billing.domain.Money;
import java.math.BigDecimal;
import java.util.Currency;
import java.util.Date;
import org.hl7.fhir.r4.model.Claim.ClaimStatus;
import org.hl7.fhir.r4.model.Claim.Use;
import org.hl7.fhir.r4.model.CodeableConcept;
import org.hl7.fhir.r4.model.Coding;
import org.hl7.fhir.r4.model.Coverage;
import org.hl7.fhir.r4.model.Coverage.CoverageStatus;
import org.hl7.fhir.r4.model.Reference;
import org.springframework.stereotype.Component;

/** Writes a claim the way insurers exchange them: as a FHIR R4 Claim. */
@Component
public class ClaimFhirMapper {

    private static final String CODES = "http://terminology.hl7.org/CodeSystem/";

    public org.hl7.fhir.r4.model.Claim toFhir(Claim claim, Invoice invoice) {
        Reference patient = new Reference("Patient/" + invoice.getPatientId());
        org.hl7.fhir.r4.model.Claim resource = new org.hl7.fhir.r4.model.Claim();
        resource.setId(claim.getId().toString());
        resource.addIdentifier().setSystem("urn:healthpack:invoice").setValue(invoice.getNumber());
        resource.setStatus(ClaimStatus.ACTIVE)
                .setUse(Use.CLAIM)
                .setType(code("claim-type", "professional"))
                .setPriority(code("processpriority", "normal"))
                .setPatient(patient)
                .setCreated(Date.from(claim.getSubmittedAt()))
                .setProvider(new Reference().setDisplay("HealthPack"))
                .setInsurer(new Reference().setDisplay(claim.getInsurer()));
        // The insurance is part of the claim itself, because we keep no list of who is insured where
        Coverage insurance = new Coverage()
                .setStatus(CoverageStatus.ACTIVE)
                .setSubscriberId(claim.getMemberNumber())
                .setBeneficiary(patient)
                .addPayor(new Reference().setDisplay(claim.getInsurer()));
        insurance.setId("coverage");
        resource.addContained(insurance);
        resource.addInsurance().setSequence(1).setFocal(true).setCoverage(new Reference("#coverage"));
        for (InvoiceLine line : invoice.getLines()) {
            addItem(resource, line, invoice);
        }
        return resource.setTotal(amount(invoice.getTotal()));
    }

    private static void addItem(org.hl7.fhir.r4.model.Claim resource, InvoiceLine line, Invoice invoice) {
        resource.addItem()
                .setSequence(resource.getItem().size())
                .setProductOrService(new CodeableConcept()
                        .addCoding(
                                new Coding().setSystem("urn:healthpack:price").setCode(line.getCode()))
                        .setText(line.getDescription()))
                .setQuantity(new org.hl7.fhir.r4.model.Quantity(line.getQuantity()))
                .setUnitPrice(amount(line.getUnitPrice()))
                .setNet(amount(line.getTotal()))
                .addEncounter(new Reference("Encounter/" + invoice.getEncounterId()));
    }

    private static CodeableConcept code(String system, String code) {
        return new CodeableConcept()
                .addCoding(new Coding().setSystem(CODES + system).setCode(code));
    }

    /** FHIR writes 65.00 and not 6500. How many digits come after the point depends on the currency. */
    private static org.hl7.fhir.r4.model.Money amount(Money money) {
        int digits = Currency.getInstance(money.currency()).getDefaultFractionDigits();
        return new org.hl7.fhir.r4.model.Money()
                .setValue(BigDecimal.valueOf(money.cents(), digits))
                .setCurrency(money.currency());
    }
}
