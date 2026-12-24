package com.yahyaelomari.healthpack.billing.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.yahyaelomari.healthpack.billing.BillingServiceApplication;
import com.yahyaelomari.healthpack.billing.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.SpringBootTest;

/** Starts the whole service, because that it doesn't start is what this is about. */
@SpringBootTest
class CurrencyCheckTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcConnectionDetails database;

    @Test
    void theServiceStartsWithTheCurrencyOfThePriceList() {
        assertThatCode(() -> startWith("EUR")).doesNotThrowAnyException();
    }

    /** Otherwise no visit would get an invoice, and only the log would say so. */
    @Test
    void theServiceDoesNotStartWithAnotherCurrencyThanThePriceList() {
        assertThatThrownBy(() -> startWith("USD"))
                .rootCause()
                .hasMessageContaining("BILLING_CURRENCY is USD")
                .hasMessageContaining("prices in EUR");
    }

    private void startWith(String currency) {
        SpringApplication.run(
                        BillingServiceApplication.class,
                        "--healthpack.billing.currency=" + currency,
                        "--server.port=0",
                        "--spring.datasource.url=" + database.getJdbcUrl(),
                        "--spring.datasource.username=" + database.getUsername(),
                        "--spring.datasource.password=" + database.getPassword())
                .close();
    }
}
