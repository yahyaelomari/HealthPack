package com.yahyaelomari.healthpack.pharmacy.service;

import static com.yahyaelomari.healthpack.pharmacy.support.TestData.NEVER_TOGETHER;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.NITROGLYCERIN;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.SILDENAFIL;
import static com.yahyaelomari.healthpack.pharmacy.support.TestData.WARFARIN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.common.encounter.VisitLookup;
import com.yahyaelomari.healthpack.common.terminology.CodeLookup;
import com.yahyaelomari.healthpack.common.terminology.CodedConcept;
import com.yahyaelomari.healthpack.pharmacy.api.dto.DispenseRequest;
import com.yahyaelomari.healthpack.pharmacy.api.dto.IssuePrescriptionRequest;
import com.yahyaelomari.healthpack.pharmacy.api.dto.IssuedPrescriptionResponse;
import com.yahyaelomari.healthpack.pharmacy.domain.PrescriptionStatus;
import com.yahyaelomari.healthpack.pharmacy.exception.AlreadyPrescribedException;
import com.yahyaelomari.healthpack.pharmacy.exception.ContraindicatedException;
import com.yahyaelomari.healthpack.pharmacy.grpc.InteractionClient;
import com.yahyaelomari.healthpack.pharmacy.repository.DispenseRepository;
import com.yahyaelomari.healthpack.pharmacy.repository.PrescriptionRepository;
import com.yahyaelomari.healthpack.pharmacy.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.proto.encounter.EncounterSummary;
import com.yahyaelomari.healthpack.proto.terminology.ConceptCategory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Which drugs a new one is checked against. Nitroglycerin was prescribed first, for 30 days each time, and sildenafil
 * must never be taken together with it.
 */
@SpringBootTest
class WhatAPatientTakesTest extends AbstractIntegrationTest {

    private static final Instant MORNING = Instant.parse("2099-01-11T08:00:00Z");
    private static final Duration SUPPLY = Duration.ofDays(30);

    @Autowired
    private PrescriptionService service;

    @Autowired
    private DispenseService dispensing;

    @Autowired
    private PrescriptionRepository prescriptions;

    @Autowired
    private DispenseRepository dispenses;

    @MockitoBean
    private VisitLookup visits;

    @MockitoBean
    private CodeLookup codes;

    @MockitoBean
    private InteractionClient interactions;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void anOpenVisit() {
        when(visits.requireOpen(any()))
                .thenReturn(EncounterSummary.newBuilder()
                        .setPatientId(UUID.randomUUID().toString())
                        .setPractitionerId(UUID.randomUUID().toString())
                        .build());
        for (CodedConcept drug : List.of(NITROGLYCERIN, SILDENAFIL, WARFARIN)) {
            when(codes.require(ConceptCategory.DRUG, drug.code())).thenReturn(drug);
        }
        when(interactions.find(SILDENAFIL.code(), Set.of(NITROGLYCERIN.code()))).thenReturn(List.of(NEVER_TOGETHER));
        itIs(MORNING);
    }

    @AfterEach
    void leaveNothingBehind() {
        dispenses.deleteAll();
        prescriptions.deleteAll();
    }

    @Test
    void whatWasHandedOutCompletelyIsStillTaken() {
        handOut(issue(NITROGLYCERIN, 0));

        assertSildenafilIsRefused();
        itIs(MORNING.plus(SUPPLY).minusSeconds(1));
        assertSildenafilIsRefused();
    }

    @Test
    void whenTheSupplyHasEndedTheDrugIsNoLongerTaken() {
        handOut(issue(NITROGLYCERIN, 0));
        itIs(MORNING.plus(SUPPLY));

        assertThat(issue(SILDENAFIL, 0).warnings()).isEmpty();

        verify(interactions).find(SILDENAFIL.code(), Set.of());
    }

    @Test
    void theLastRefillLastsAsLongAsTheFirstTime() {
        IssuedPrescriptionResponse nitroglycerin = issue(NITROGLYCERIN, 1);
        handOut(nitroglycerin);
        Instant refill = MORNING.plus(SUPPLY);
        itIs(refill);
        handOut(nitroglycerin);
        assertThat(service.findById(nitroglycerin.id()).status()).isEqualTo(PrescriptionStatus.COMPLETED);

        itIs(refill.plus(SUPPLY).minusSeconds(1));
        assertSildenafilIsRefused();

        itIs(refill.plus(SUPPLY));
        assertThat(issue(SILDENAFIL, 0).warnings()).isEmpty();
    }

    @Test
    void aRefillThatWasFetchedEarlyIsTakenAfterWhatWasLeft() {
        IssuedPrescriptionResponse nitroglycerin = issue(NITROGLYCERIN, 1);
        handOut(nitroglycerin);
        itIs(MORNING.plus(Duration.ofDays(25)));
        handOut(nitroglycerin);

        itIs(MORNING.plus(SUPPLY).plus(SUPPLY).minusSeconds(1));
        assertSildenafilIsRefused();

        itIs(MORNING.plus(SUPPLY).plus(SUPPLY));
        assertThat(issue(SILDENAFIL, 0).warnings()).isEmpty();
    }

    @Test
    void aRenewalThatWasFetchedEarlyIsTakenAfterWhatWasLeft() {
        handOut(issue(NITROGLYCERIN, 0));
        itIs(MORNING.plus(Duration.ofDays(25)));
        handOut(issue(NITROGLYCERIN, 0));

        itIs(MORNING.plus(SUPPLY).plus(SUPPLY).minusSeconds(1));
        assertSildenafilIsRefused();

        itIs(MORNING.plus(SUPPLY).plus(SUPPLY));
        assertThat(issue(SILDENAFIL, 0).warnings()).isEmpty();
    }

    @Test
    void aRenewalAfterTheOldSupplyEndedCountsFromNow() {
        handOut(issue(NITROGLYCERIN, 0));
        Instant later = MORNING.plus(SUPPLY).plus(Duration.ofDays(10));
        itIs(later);
        handOut(issue(NITROGLYCERIN, 0));

        itIs(later.plus(SUPPLY).minusSeconds(1));
        assertSildenafilIsRefused();

        itIs(later.plus(SUPPLY));
        assertThat(issue(SILDENAFIL, 0).warnings()).isEmpty();
    }

    /** Nobody knows how much of it the patient takes a day, so this counts too long rather than too short. */
    @Test
    void lessThanPrescribedStillCountsForAllDays() {
        dispensing.dispense(issue(NITROGLYCERIN, 0).id(), UUID.randomUUID(), new DispenseRequest(0L, 1));
        itIs(MORNING.plus(SUPPLY).minusSeconds(1));

        assertSildenafilIsRefused();
    }

    @Test
    void aPrescriptionThatNobodyFetchedYetCountsHoweverOldItIs() {
        issue(NITROGLYCERIN, 0);
        itIs(MORNING.plus(Duration.ofDays(300)));

        assertSildenafilIsRefused();
    }

    @Test
    void whatWasCancelledShouldNoLongerBeTaken() {
        IssuedPrescriptionResponse stopped = issue(NITROGLYCERIN, 2);
        handOut(stopped);
        service.cancel(stopped.id(), "a headache");

        assertThat(issue(SILDENAFIL, 0).warnings()).isEmpty();
    }

    @Test
    void aRenewalIsNotCheckedAgainstItsOwnOldSupply() {
        handOut(issue(WARFARIN, 0));

        issue(WARFARIN, 0);

        verify(interactions, times(2)).find(WARFARIN.code(), Set.of());
        assertThat(prescriptions.count()).isEqualTo(2);
    }

    @Test
    void aRenewedDrugCountsOnceForTheOthers() {
        handOut(issue(NITROGLYCERIN, 0));
        issue(NITROGLYCERIN, 0);

        assertSildenafilIsRefused();
        assertThatThrownBy(() -> issue(NITROGLYCERIN, 0)).isInstanceOf(AlreadyPrescribedException.class);
    }

    @Test
    void aDrugThatIsHandedOutDuringTheCheckIsNotOverlooked() {
        IssuedPrescriptionResponse nitroglycerin = issue(NITROGLYCERIN, 0);
        UUID key = UUID.randomUUID();
        when(interactions.find(SILDENAFIL.code(), Set.of(NITROGLYCERIN.code()))).thenAnswer(check -> {
            dispensing.dispense(nitroglycerin.id(), key, new DispenseRequest(0L, null)); // completes it, once
            return List.of(NEVER_TOGETHER);
        });

        IssuedPrescriptionResponse sildenafil =
                service.issue(request(SILDENAFIL, 0, "stops the other one today", NITROGLYCERIN.code()));

        assertThat(sildenafil.warnings()).hasSize(1);
        assertThat(sildenafil.overrideReason()).isEqualTo("stops the other one today");
        // Before it was handed out, and again after it
        verify(interactions, times(2)).find(SILDENAFIL.code(), Set.of(NITROGLYCERIN.code()));
    }

    private void assertSildenafilIsRefused() {
        assertThatThrownBy(() -> issue(SILDENAFIL, 0)).isInstanceOf(ContraindicatedException.class);
    }

    private void itIs(Instant now) {
        when(clock.instant()).thenReturn(now);
    }

    private void handOut(IssuedPrescriptionResponse prescription) {
        long version = service.findById(prescription.id()).version();
        dispensing.dispense(prescription.id(), UUID.randomUUID(), new DispenseRequest(version, null));
    }

    private IssuedPrescriptionResponse issue(CodedConcept drug, int refills) {
        return service.issue(request(drug, refills, null));
    }

    private static IssuePrescriptionRequest request(
            CodedConcept drug, int refills, String overrideReason, String... about) {
        return new IssuePrescriptionRequest(
                UUID.randomUUID(),
                drug.code(),
                "1 a day",
                30,
                (int) SUPPLY.toDays(),
                refills,
                overrideReason,
                Set.of(about));
    }
}
