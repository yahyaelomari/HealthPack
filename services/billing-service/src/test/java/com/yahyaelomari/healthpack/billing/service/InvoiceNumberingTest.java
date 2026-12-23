package com.yahyaelomari.healthpack.billing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.yahyaelomari.healthpack.billing.api.dto.InvoiceResponse;
import com.yahyaelomari.healthpack.billing.domain.Invoice;
import com.yahyaelomari.healthpack.billing.repository.InvoiceRepository;
import com.yahyaelomari.healthpack.billing.repository.PriceRepository;
import com.yahyaelomari.healthpack.billing.support.AbstractIntegrationTest;
import com.yahyaelomari.healthpack.common.error.StatusConflictException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** The numbers have no gap and are never given twice, also when many invoices are issued at the same moment. */
@SpringBootTest
class InvoiceNumberingTest extends AbstractIntegrationTest {

    private static final String REFUSED = "refused";

    @Autowired
    private InvoiceService service;

    @Autowired
    private InvoiceRepository invoices;

    @Autowired
    private PriceRepository prices;

    @Autowired
    private JdbcClient jdbc;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void itIsSummer() {
        when(clock.instant()).thenReturn(Instant.parse("2026-07-01T10:00:00Z"));
    }

    @AfterEach
    void leaveNothingBehind() {
        invoices.deleteAll();
        jdbc.sql("DELETE FROM invoice_counter").update();
    }

    @Test
    void invoicesIssuedAtOnceGetNumbersWithoutAGap() throws Exception {
        // The empty ones take a number, are refused, and have to give it back while the others wait for theirs
        List<UUID> complete = drafts(5, true);
        List<UUID> empty = drafts(3, false);

        List<String> numbers =
                issueAtOnce(Stream.concat(empty.stream(), complete.stream()).toList());

        assertThat(numbers)
                .containsExactlyInAnyOrder(
                        "2026-000001",
                        "2026-000002",
                        "2026-000003",
                        "2026-000004",
                        "2026-000005",
                        REFUSED,
                        REFUSED,
                        REFUSED);
    }

    @Test
    void twoClicksOnOneInvoiceIssueItOnce() throws Exception {
        UUID invoice = drafts(1, true).getFirst();

        assertThat(issueAtOnce(List.of(invoice, invoice))).containsExactlyInAnyOrder("2026-000001", REFUSED);

        UUID next = drafts(1, true).getFirst();
        assertThat(service.issue(next).number()).isEqualTo("2026-000002");
    }

    @Test
    void everyYearCountsFromOne() {
        List<UUID> three = drafts(3, true);

        InvoiceResponse summer = service.issue(three.get(0));
        when(clock.instant()).thenReturn(Instant.parse("2027-01-04T10:00:00Z"));
        InvoiceResponse january = service.issue(three.get(1));
        InvoiceResponse later = service.issue(three.get(2));

        assertThat(List.of(summer.number(), january.number(), later.number()))
                .containsExactly("2026-000001", "2027-000001", "2027-000002");
    }

    /** @return the number of each, or that it was refused */
    private List<String> issueAtOnce(List<UUID> ids) throws Exception {
        CyclicBarrier start = new CyclicBarrier(ids.size());
        List<String> numbers = new ArrayList<>();
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<String>> answers = ids.stream()
                    .map(id -> threads.submit(() -> {
                        start.await(10, TimeUnit.SECONDS);
                        return issue(id);
                    }))
                    .toList();
            for (Future<String> answer : answers) {
                numbers.add(answer.get(30, TimeUnit.SECONDS));
            }
        }
        return numbers;
    }

    private String issue(UUID id) {
        try {
            return service.issue(id).number();
        } catch (StatusConflictException _) {
            return REFUSED;
        }
    }

    private List<UUID> drafts(int count, boolean withLine) {
        return IntStream.range(0, count).mapToObj(_ -> draft(withLine)).toList();
    }

    private UUID draft(boolean withLine) {
        Invoice draft = Invoice.builder()
                .encounterId(UUID.randomUUID())
                .patientId(UUID.randomUUID())
                .currency("EUR")
                .build();
        if (withLine) {
            draft.addLine(prices.findById("VISIT-AMB").orElseThrow(), 1);
        }
        return invoices.saveAndFlush(draft).getId();
    }
}
