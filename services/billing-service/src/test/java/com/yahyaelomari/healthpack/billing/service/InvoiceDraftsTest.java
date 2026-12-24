package com.yahyaelomari.healthpack.billing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.billing.api.dto.InvoiceLineResponse;
import com.yahyaelomari.healthpack.billing.api.dto.InvoiceResponse;
import com.yahyaelomari.healthpack.billing.domain.InvoiceStatus;
import com.yahyaelomari.healthpack.billing.domain.Money;
import com.yahyaelomari.healthpack.billing.domain.VisitType;
import com.yahyaelomari.healthpack.billing.grpc.Visit;
import com.yahyaelomari.healthpack.billing.grpc.VisitClient;
import com.yahyaelomari.healthpack.billing.repository.InvoiceRepository;
import com.yahyaelomari.healthpack.billing.support.AbstractIntegrationTest;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Which invoice a finished visit gets. clinical-service is a stand-in, and FinishedVisitListenerTest has Kafka. */
@SpringBootTest
class InvoiceDraftsTest extends AbstractIntegrationTest {

    private final UUID encounter = UUID.randomUUID();
    private final UUID patient = UUID.randomUUID();

    @Autowired
    private InvoiceDrafts drafts;

    @Autowired
    private InvoiceService service;

    @Autowired
    private InvoiceRepository invoices;

    @MockitoBean
    private VisitClient visits;

    @AfterEach
    void leaveNothingBehind() {
        invoices.deleteAll();
    }

    @ParameterizedTest
    @CsvSource({
        "AMBULATORY, VISIT-AMB, 6500",
        "EMERGENCY,  VISIT-EMR, 19000",
        "INPATIENT,  VISIT-INP, 42000",
        "VIRTUAL,    VISIT-VIR, 4500"
    })
    void theVisitIsTheFirstLine(VisitType type, String code, long cents) {
        when(visits.find(encounter)).thenReturn(Optional.of(new Visit(patient, type)));

        drafts.startFor(encounter);

        InvoiceResponse draft = onlyInvoice();
        assertThat(draft.status()).isEqualTo(InvoiceStatus.DRAFT);
        assertThat(draft.encounterId()).isEqualTo(encounter);
        assertThat(draft.patientId()).isEqualTo(patient);
        assertThat(draft.lines())
                .singleElement()
                .extracting(InvoiceLineResponse::code, InvoiceLineResponse::quantity)
                .containsExactly(code, 1);
        assertThat(draft.total()).isEqualTo(new Money(cents, "EUR"));
    }

    @Test
    void aVisitIsChargedOnceAlsoWhenItsInvoiceIsVoid() {
        when(visits.find(encounter)).thenReturn(Optional.of(new Visit(patient, VisitType.VIRTUAL)));

        drafts.startFor(encounter);
        drafts.startFor(encounter);
        service.markVoid(onlyInvoice().id(), "nothing to charge");
        drafts.startFor(encounter);

        assertThat(onlyInvoice().status()).isEqualTo(InvoiceStatus.VOID);
        verify(visits, times(1)).find(any());
    }

    @Test
    void twoCopiesOfTheServiceAtTheSameMomentMakeOneInvoice() throws Exception {
        // Both are past the look into the database when they get their answer, so only the constraint is left
        CyclicBarrier both = new CyclicBarrier(2);
        when(visits.find(encounter)).thenAnswer(_ -> {
            both.await(10, TimeUnit.SECONDS);
            return Optional.of(new Visit(patient, VisitType.AMBULATORY));
        });

        try (ExecutorService copies = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> one = copies.submit(() -> drafts.startFor(encounter));
            Future<?> two = copies.submit(() -> drafts.startFor(encounter));
            one.get(30, TimeUnit.SECONDS);
            two.get(30, TimeUnit.SECONDS);
        }

        verify(visits, times(2)).find(encounter);
        assertThat(onlyInvoice().lines()).hasSize(1);
    }

    @Test
    void aVisitOfANewTypeGetsAnEmptyInvoiceThatAnAdministratorCompletes() {
        when(visits.find(encounter)).thenReturn(Optional.of(new Visit(patient, null)));

        drafts.startFor(encounter);

        assertThat(onlyInvoice().lines()).isEmpty();
        assertThat(onlyInvoice().total()).isEqualTo(new Money(0, "EUR"));
    }

    @Test
    void anyOtherProblemWithTheDatabaseIsNotMistakenForASecondInvoice() {
        when(visits.find(encounter)).thenReturn(Optional.of(new Visit(null, VisitType.AMBULATORY)));

        assertThatThrownBy(() -> drafts.startFor(encounter)).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(invoices.count()).isZero();
    }

    private InvoiceResponse onlyInvoice() {
        assertThat(invoices.count()).isOne();
        return service.findById(invoices.findAll().getFirst().getId());
    }
}
